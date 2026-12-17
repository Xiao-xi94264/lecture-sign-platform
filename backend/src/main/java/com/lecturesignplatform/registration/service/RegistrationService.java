package com.lecturesignplatform.registration.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.common.cache.RedisLock;
import com.lecturesignplatform.common.db.DeadlockRetry;
import com.lecturesignplatform.common.enums.RegistrationStatus;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.registration.dto.RegistrationAuditDTO;
import com.lecturesignplatform.registration.dto.RegistrationQueryDTO;
import com.lecturesignplatform.registration.entity.Registration;
import com.lecturesignplatform.registration.entity.StatusLog;
import com.lecturesignplatform.registration.mapper.RegistrationMapper;
import com.lecturesignplatform.registration.mapper.StatusLogMapper;
import com.lecturesignplatform.registration.support.CurrentUserResolver;
import com.lecturesignplatform.registration.support.LectureBrief;
import com.lecturesignplatform.registration.support.LectureQueryPort;
import com.lecturesignplatform.registration.support.RegistrationErrorCodes;
import com.lecturesignplatform.registration.support.UserNamePort;
import com.lecturesignplatform.registration.vo.RegistrationDetailVO;
import com.lecturesignplatform.registration.vo.RegistrationVO;
import com.lecturesignplatform.registration.vo.StatusLogVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 报名业务：报名 / 取消 / 候补 / 审核 / 转正 / 未签到取消。
 * <p>
 * 名额并发控制的三道防线（答辩必问，按这个顺序讲）：
 * <ol>
 *   <li><b>唯一键</b>{@code uk_lecture_user}：一个人对同一讲座只有一条记录，连点两下也只是同一条；</li>
 *   <li><b>SELECT ... FOR UPDATE</b>：{@code countOccupiedForUpdate} 在 lecture_id 索引上加 next-key 锁，
 *       同讲座的并发报名被串行化，不会两个请求都读到"还剩 1 个"；</li>
 *   <li><b>状态机条件更新</b>：{@code transit} 带旧状态做 WHERE，并发改同一条单时后到者更新 0 行并报错，
 *       不会出现"已取消又被扣一次"。</li>
 * </ol>
 * 所有写操作都在 {@code @Transactional} 内，锁与事务边界一致，提交即释放。
 *
 * @author lhg
 */
@Service
@RequiredArgsConstructor
public class RegistrationService {

    /** 占用名额的状态（WAITLISTED 不占；CANCELLED / NO_SHOW / ARCHIVED 已释放） */
    private static final Set<RegistrationStatus> SEAT_HOLDING = Set.of(
            RegistrationStatus.REGISTERED,
            RegistrationStatus.CHECKED_IN,
            RegistrationStatus.ATTENDED,
            RegistrationStatus.EVALUATED);

    private final RegistrationMapper registrationMapper;
    private final StatusLogMapper statusLogMapper;
    private final RegistrationStateMachine stateMachine;
    private final CurrentUserResolver currentUser;
    /** Redis 分布式锁：报名接口的"第一级锁"，抢不到直接拒绝，不打数据库 */
    private final RedisLock redisLock;
    /** 用 ObjectProvider 拿 lecture 端口：对方还没实现时不会启动失败，自动退回 mock */
    private final ObjectProvider<LectureQueryPort> lectureQueryPortProvider;
    /** 同样用 ObjectProvider：auth 域的姓名端口没实现时列表只是不显示姓名，不影响启动 */
    private final ObjectProvider<UserNamePort> userNamePortProvider;

    private final LectureQueryPort fallbackPort = new com.lecturesignplatform.registration.support.FallbackLectureQueryPort();

    // ==================================================================
    // 一、报名
    // ==================================================================

    /**
     * 报名。有名额直接 REGISTERED，名额满自动转 WAITLISTED 并排队。
     */
    @DeadlockRetry(maxAttempts = 3)
    @Transactional(rollbackFor = Exception.class)
    public RegistrationVO register(Long lectureId) {
        Long userId = currentUser.requireUserId();
        // 第一级锁（Redis）：同一人同一讲座的瞬时重复点击在这里就被挡掉，不必打到数据库。
        // 第二级锁（InnoDB 行锁 countOccupiedForUpdate）在下面兜底，Redis 挂了也不会超卖。
        String lockKey = "lock:reg:" + lectureId + ":" + userId;
        String lockToken = redisLock.tryLock(lockKey, Duration.ofSeconds(3));
        if (lockToken == null) {
            throw new BizException(RegistrationErrorCodes.DUPLICATE_REGISTRATION, "报名请求正在处理，请稍后再试");
        }
        try {
            return doRegister(lectureId, userId);
        } finally {
            redisLock.unlock(lockKey, lockToken);
        }
    }

    private RegistrationVO doRegister(Long lectureId, Long userId) {
        LectureBrief lecture = lecturePort().getBrief(lectureId);
        if (lecture == null) {
            throw new BizException(RegistrationErrorCodes.LECTURE_NOT_OPEN, "讲座不存在：" + lectureId);
        }
        if (!lecture.registrationOpen()) {
            throw new BizException(RegistrationErrorCodes.LECTURE_NOT_OPEN, "该讲座未开放报名或报名已截止");
        }

        Registration exist = findByLectureAndUser(lectureId, userId);
        if (exist != null) {
            switch (exist.getStatus()) {
                case CANCELLED -> {
                    // 取消过的人再次报名：复活原单，不新插（唯一键保证一人一单，日志链也不会断）
                    return revive(exist, lecture, userId);
                }
                case WAITLISTED -> throw new BizException(RegistrationErrorCodes.DUPLICATE_REGISTRATION,
                        "你已在候补队列中，队号 " + exist.getQueueNo());
                case NO_SHOW -> throw new BizException(RegistrationErrorCodes.DUPLICATE_REGISTRATION,
                        "该讲座你已错过签到，不能重新报名");
                default -> throw new BizException(RegistrationErrorCodes.DUPLICATE_REGISTRATION, "你已报名该讲座");
            }
        }

        // ← 并发串行化点：先加锁再数名额，锁释放前别的请求进不来
        long occupied = registrationMapper.countOccupiedForUpdate(lectureId);
        boolean hasSeat = lecture.unlimited() || occupied < lecture.capacity();

        Registration registration = new Registration();
        registration.setLectureId(lectureId);
        registration.setUserId(userId);
        registration.setAppliedAt(LocalDateTime.now());
        registration.setStatus(hasSeat ? RegistrationStatus.REGISTERED : RegistrationStatus.WAITLISTED);
        if (!hasSeat) {
            registration.setQueueNo(registrationMapper.maxWaitlistQueueNo(lectureId) + 1);
            registration.setRemark("名额已满，进入候补");
        }
        registrationMapper.insert(registration);

        stateMachine.appendLog(registration.getId(), null, registration.getStatus(), userId, "USER",
                hasSeat ? "用户报名，占用名额" : "名额已满，进入候补队列");
        return toVO(registration, lecture, null);
    }

    /** 取消过的报名单重新报名 */
    private RegistrationVO revive(Registration exist, LectureBrief lecture, Long userId) {
        long occupied = registrationMapper.countOccupiedForUpdate(lecture.id());
        boolean hasSeat = lecture.unlimited() || occupied < lecture.capacity();
        RegistrationStatus target = hasSeat ? RegistrationStatus.REGISTERED : RegistrationStatus.WAITLISTED;

        Registration revived = stateMachine.transit(exist.getId(), target, userId, "USER",
                hasSeat ? "用户取消后重新报名，占用名额" : "用户取消后重新报名，名额已满进入候补");

        // 报名字段归位：报名时间刷新（候补排序按最新时间算），候补则重新领队号
        LambdaUpdateWrapper<Registration> fix = Wrappers.<Registration>lambdaUpdate()
                .eq(Registration::getId, exist.getId())
                .set(Registration::getAppliedAt, LocalDateTime.now());
        Integer queueNo = null;
        if (target == RegistrationStatus.WAITLISTED) {
            queueNo = registrationMapper.maxWaitlistQueueNo(lecture.id()) + 1;
            fix.set(Registration::getQueueNo, queueNo);
        }
        registrationMapper.update(null, fix);
        if (queueNo != null) {
            revived.setQueueNo(queueNo);
        }
        return toVO(revived, lecture, null);
    }

    // ==================================================================
    // 二、取消（用户主动 / 未签到）
    // ==================================================================

    /** 用户主动取消。若原先占着名额，取消后自动把候补队首转正。 */
    @Transactional(rollbackFor = Exception.class)
    public void cancelBySelf(Long registrationId) {
        Long userId = currentUser.requireUserId();
        Registration registration = requireRegistration(registrationId);
        if (!registration.getUserId().equals(userId)) {
            throw new BizException(RegistrationErrorCodes.NOT_OWNER, "只能取消自己的报名");
        }
        RegistrationStatus from = registration.getStatus();
        if (from != RegistrationStatus.REGISTERED && from != RegistrationStatus.WAITLISTED) {
            throw new BizException(RegistrationErrorCodes.ILLEGAL_TRANSITION,
                    "当前状态（" + RegistrationStateMachine.textOf(from) + "）不允许取消");
        }
        boolean heldSeat = SEAT_HOLDING.contains(from);
        stateMachine.transit(registrationId, RegistrationStatus.CANCELLED, userId, "USER", "用户主动取消报名");

        if (heldSeat) {
            // 名额刚刚释放，队首候补立刻补位（同一事务，补位失败则整体回滚，不会出现"名额凭空消失"）
            promoteFirstWaitlist(registration.getLectureId(), userId, "名额释放，候补队首自动转正");
        }
    }

    /**
     * 未签到取消（异常分支）。讲座开始后仍未签到，主讲人/管理员手动或定时任务触发。
     * <p>
     * 注意：此时报名早已截止，<b>不做候补补位</b>，否则会出现"讲座都开始了还在放名额"的怪现象。
     */
    @Transactional(rollbackFor = Exception.class)
    public void markNoShow(Long registrationId, RegistrationAuditDTO dto) {
        requireManager();
        Registration registration = requireRegistration(registrationId);
        if (registration.getStatus() != RegistrationStatus.REGISTERED) {
            throw new BizException(RegistrationErrorCodes.ILLEGAL_TRANSITION,
                    "只有「已报名」才能判定未签到，当前为「"
                            + RegistrationStateMachine.textOf(registration.getStatus()) + "」");
        }
        LectureBrief lecture = lecturePort().getBrief(registration.getLectureId());
        if (lecture != null && lecture.startTime() != null && lecture.startTime().isAfter(LocalDateTime.now())) {
            throw new BizException(RegistrationErrorCodes.LECTURE_NOT_FINISHED, "讲座尚未开始，不能标记未签到");
        }
        String remark = dto != null && StringUtils.hasText(dto.getRemark())
                ? dto.getRemark()
                : "讲座开始后未签到，系统取消";
        stateMachine.transit(registrationId, RegistrationStatus.NO_SHOW,
                currentUser.requireUserId(), currentUser.operatorType(), remark);
    }

    /** 对整场讲座批量判定未签到，供定时任务与"一键收尾"按钮复用 */
    @Transactional(rollbackFor = Exception.class)
    public int markNoShowByLecture(Long lectureId) {
        List<Registration> candidates = registrationMapper.selectList(Wrappers.<Registration>lambdaQuery()
                .eq(Registration::getLectureId, lectureId)
                .eq(Registration::getStatus, RegistrationStatus.REGISTERED));
        int count = 0;
        for (Registration candidate : candidates) {
            stateMachine.transit(candidate.getId(), RegistrationStatus.NO_SHOW, null, "SYSTEM",
                    "讲座开始后未签到，系统自动取消");
            count++;
        }
        return count;
    }

    // ==================================================================
    // 三、审核与转正
    // ==================================================================

    /** 审核报名单：确认这条报名有效，记录审核人与时间（状态不变，因此不写 status_log） */
    @Transactional(rollbackFor = Exception.class)
    public RegistrationVO approve(Long registrationId, RegistrationAuditDTO dto) {
        requireManager();
        Registration registration = requireRegistration(registrationId);
        if (registration.getStatus() != RegistrationStatus.REGISTERED) {
            throw new BizException(RegistrationErrorCodes.ILLEGAL_TRANSITION,
                    "只有「已报名」需要审核，当前为「"
                            + RegistrationStateMachine.textOf(registration.getStatus()) + "」");
        }
        Long operatorId = currentUser.requireUserId();
        registrationMapper.update(null, Wrappers.<Registration>lambdaUpdate()
                .eq(Registration::getId, registrationId)
                .set(Registration::getApprovedBy, operatorId)
                .set(Registration::getApprovedAt, LocalDateTime.now())
                .set(StringUtils.hasText(dto == null ? null : dto.getRemark()),
                        Registration::getRemark, dto == null ? null : dto.getRemark()));
        return toVO(requireRegistration(registrationId), lecturePort().getBrief(registration.getLectureId()), null);
    }

    /** 候补转正：必须还有名额，否则明确告知"名额已满"，不允许超员 */
    @Transactional(rollbackFor = Exception.class)
    public RegistrationVO promote(Long registrationId, RegistrationAuditDTO dto) {
        requireManager();
        Registration registration = requireRegistration(registrationId);
        if (registration.getStatus() != RegistrationStatus.WAITLISTED) {
            throw new BizException(RegistrationErrorCodes.NOT_IN_WAITLIST, "该报名单不在候补状态");
        }
        LectureBrief lecture = lecturePort().getBrief(registration.getLectureId());
        long occupied = registrationMapper.countOccupiedForUpdate(registration.getLectureId());
        if (lecture != null && !lecture.unlimited() && occupied >= lecture.capacity()) {
            throw new BizException(RegistrationErrorCodes.NO_SEAT_LEFT, "名额已满，无法转正");
        }
        String remark = dto != null && StringUtils.hasText(dto.getRemark())
                ? dto.getRemark()
                : "管理员手动转正";
        Registration promoted = stateMachine.transit(registrationId, RegistrationStatus.REGISTERED,
                currentUser.requireUserId(), currentUser.operatorType(), remark);
        return toVO(promoted, lecture, null);
    }

    /** 把候补队首转正，返回被转正的报名单ID；队列空则返回 null */
    @Transactional(rollbackFor = Exception.class)
    public Long promoteFirstWaitlist(Long lectureId, Long operatorId, String remark) {
        LectureBrief lecture = lecturePort().getBrief(lectureId);
        long occupied = registrationMapper.countOccupiedForUpdate(lectureId);
        if (lecture != null && !lecture.unlimited() && occupied >= lecture.capacity()) {
            return null;
        }
        Registration first = registrationMapper.selectFirstWaitlistForUpdate(lectureId);
        if (first == null) {
            return null;
        }
        stateMachine.transit(first.getId(), RegistrationStatus.REGISTERED, operatorId, "SYSTEM", remark);
        return first.getId();
    }

    // ==================================================================
    // 四、查询
    // ==================================================================

    /** 我的报名（分页） */
    public PageVO<RegistrationVO> mine(RegistrationQueryDTO query) {
        Long userId = currentUser.requireUserId();
        LambdaQueryWrapper<Registration> wrapper = Wrappers.<Registration>lambdaQuery()
                .eq(Registration::getUserId, userId)
                .eq(query.getLectureId() != null, Registration::getLectureId, query.getLectureId())
                .eq(StringUtils.hasText(query.getStatus()), Registration::getStatus, parseStatus(query.getStatus()))
                .like(StringUtils.hasText(query.getKeyword()), Registration::getRemark, query.getKeyword())
                .orderByDesc(Registration::getAppliedAt);
        Page<Registration> page = registrationMapper.selectPage(
                new Page<>(query.safePage(), query.safePageSize()), wrapper);
        return pageOf(page, query);
    }

    /** 某讲座的报名列表（主讲人 / 管理员） */
    public PageVO<RegistrationVO> listByLecture(Long lectureId, RegistrationQueryDTO query) {
        requireManager();
        LambdaQueryWrapper<Registration> wrapper = Wrappers.<Registration>lambdaQuery()
                .eq(Registration::getLectureId, lectureId)
                .ne(Registration::getStatus, RegistrationStatus.CANCELLED)
                .eq(StringUtils.hasText(query.getStatus()), Registration::getStatus, parseStatus(query.getStatus()))
                .like(StringUtils.hasText(query.getKeyword()), Registration::getRemark, query.getKeyword())
                .orderByAsc(Registration::getAppliedAt);
        Page<Registration> page = registrationMapper.selectPage(
                new Page<>(query.safePage(), query.safePageSize()), wrapper);
        return pageOf(page, query);
    }

    /** 候补队列（按队号正序，队号 1 在队首） */
    public PageVO<RegistrationVO> waitlist(Long lectureId, RegistrationQueryDTO query) {
        requireManager();
        LambdaQueryWrapper<Registration> wrapper = Wrappers.<Registration>lambdaQuery()
                .eq(Registration::getLectureId, lectureId)
                .eq(Registration::getStatus, RegistrationStatus.WAITLISTED)
                .orderByAsc(Registration::getQueueNo)
                .orderByAsc(Registration::getAppliedAt);
        Page<Registration> page = registrationMapper.selectPage(
                new Page<>(query.safePage(), query.safePageSize()), wrapper);
        return pageOf(page, query);
    }

    /** 报名详情：单据 + 状态时间线 + 当前身份可执行的动作 */
    public RegistrationDetailVO detail(Long registrationId) {
        Registration registration = requireRegistration(registrationId);
        boolean owner = registration.getUserId().equals(currentUser.currentUserId());
        if (!owner && !currentUser.isManager()) {
            throw new BizException(RegistrationErrorCodes.NOT_OWNER, "无权查看该报名单");
        }
        LectureBrief lecture = lecturePort().getBrief(registration.getLectureId());

        RegistrationDetailVO vo = new RegistrationDetailVO();
        copyTo(vo, registration, lecture, waitlistAhead(registration));
        vo.setLogs(logs(registrationId));
        vo.setAllowedActions(allowedActions(registration, owner));
        return vo;
    }

    /** 状态时间线 */
    public List<StatusLogVO> logs(Long registrationId) {
        List<StatusLog> logs = statusLogMapper.selectList(Wrappers.<StatusLog>lambdaQuery()
                .eq(StatusLog::getRegistrationId, registrationId)
                .orderByAsc(StatusLog::getCreateTime));
        List<StatusLogVO> result = new ArrayList<>(logs.size());
        for (StatusLog log : logs) {
            StatusLogVO vo = new StatusLogVO();
            vo.setFromStatus(log.getFromStatus());
            vo.setToStatus(log.getToStatus());
            vo.setToStatusText(RegistrationStateMachine.textOf(parseStatus(log.getToStatus())));
            vo.setOperatorId(log.getOperatorId());
            vo.setOperatorType(log.getOperatorType());
            vo.setRemark(log.getRemark());
            vo.setCreateTime(log.getCreateTime());
            result.add(vo);
        }
        return result;
    }

    // ==================================================================
    // 内部工具
    // ==================================================================

    private LectureQueryPort lecturePort() {
        LectureQueryPort port = lectureQueryPortProvider.getIfAvailable();
        return port != null ? port : fallbackPort;
    }

    private Registration requireRegistration(Long id) {
        Registration registration = registrationMapper.selectById(id);
        if (registration == null) {
            throw new BizException(RegistrationErrorCodes.REGISTRATION_NOT_FOUND, "报名单不存在：" + id);
        }
        return registration;
    }

    private void requireManager() {
        if (!currentUser.isManager()) {
            throw new BizException(RegistrationErrorCodes.NOT_OWNER, "仅管理员或主讲人可执行该操作");
        }
    }

    private Registration findByLectureAndUser(Long lectureId, Long userId) {
        return registrationMapper.selectOne(Wrappers.<Registration>lambdaQuery()
                .eq(Registration::getLectureId, lectureId)
                .eq(Registration::getUserId, userId));
    }

    /** 前面还有多少人在排队（只统计队号比我小的候补） */
    private Integer waitlistAhead(Registration registration) {
        if (registration.getStatus() != RegistrationStatus.WAITLISTED || registration.getQueueNo() == null) {
            return null;
        }
        Long ahead = registrationMapper.selectCount(Wrappers.<Registration>lambdaQuery()
                .eq(Registration::getLectureId, registration.getLectureId())
                .eq(Registration::getStatus, RegistrationStatus.WAITLISTED)
                .lt(Registration::getQueueNo, registration.getQueueNo()));
        return ahead == null ? 0 : ahead.intValue();
    }

    private List<String> allowedActions(Registration registration, boolean owner) {
        List<String> actions = new ArrayList<>();
        RegistrationStatus status = registration.getStatus();
        if (owner && (status == RegistrationStatus.REGISTERED || status == RegistrationStatus.WAITLISTED)) {
            actions.add("CANCEL");
        }
        if (currentUser.isManager()) {
            if (status == RegistrationStatus.WAITLISTED) {
                actions.add("PROMOTE");
            }
            if (status == RegistrationStatus.REGISTERED) {
                actions.add("APPROVE");
                actions.add("MARK_NO_SHOW");
            }
        }
        return actions;
    }

    private PageVO<RegistrationVO> pageOf(Page<Registration> page, RegistrationQueryDTO query) {
        List<Registration> records = page.getRecords();
        // 一次性批量回填讲座信息，避免列表里每行查一次讲座（N+1）
        Map<Long, LectureBrief> briefs = lecturePort().mapByIds(
                records.stream().map(Registration::getLectureId).toList());
        List<RegistrationVO> list = new ArrayList<>(records.size());
        for (Registration registration : records) {
            list.add(toVO(registration, briefs.get(registration.getLectureId()), waitlistAhead(registration)));
        }
        fillUserNames(list);
        return PageVO.of(list, page.getTotal(), query.safePage(), query.safePageSize());
    }

    /**
     * 回填真实姓名：走 {@link UserNamePort}（auth 域实现），不在报名域直接查 sys_user。
     * 端口未实现时静默跳过，{@code userName} 保持 null，前端有「用户 #ID」兜底。
     */
    private void fillUserNames(List<RegistrationVO> list) {
        UserNamePort port = userNamePortProvider.getIfAvailable();
        if (port == null || list.isEmpty()) {
            return;
        }
        List<Long> userIds = list.stream()
                .map(RegistrationVO::getUserId)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (userIds.isEmpty()) {
            return;
        }
        Map<Long, String> names = port.findRealNames(userIds);
        if (names == null || names.isEmpty()) {
            return;
        }
        for (RegistrationVO vo : list) {
            String name = names.get(vo.getUserId());
            if (name != null) {
                vo.setUserName(name);
            }
        }
    }

    private RegistrationVO toVO(Registration registration, LectureBrief lecture, Integer waitlistAhead) {
        RegistrationVO vo = new RegistrationVO();
        copyTo(vo, registration, lecture, waitlistAhead);
        return vo;
    }

    private void copyTo(RegistrationVO vo, Registration registration, LectureBrief lecture, Integer waitlistAhead) {
        vo.setId(registration.getId());
        vo.setLectureId(registration.getLectureId());
        vo.setUserId(registration.getUserId());
        vo.setStatus(registration.getStatus());
        vo.setStatusText(RegistrationStateMachine.textOf(registration.getStatus()));
        vo.setQueueNo(registration.getQueueNo());
        vo.setWaitlistAhead(waitlistAhead);
        vo.setAppliedAt(registration.getAppliedAt());
        vo.setApprovedAt(registration.getApprovedAt());
        vo.setRemark(registration.getRemark());
        vo.setCreateTime(registration.getCreateTime());
        if (lecture != null) {
            vo.setLectureTitle(lecture.title());
            vo.setLectureStartTime(lecture.startTime());
            vo.setLectureLocation(lecture.location());
            vo.setLectureCapacity(lecture.capacity());
        }
    }

    private RegistrationStatus parseStatus(String status) {
        if (!StringUtils.hasText(status)) {
            return null;
        }
        try {
            return RegistrationStatus.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}