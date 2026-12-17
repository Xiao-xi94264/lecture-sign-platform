package com.lecturesignplatform.checkin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.checkin.dto.BatchCheckinDTO;
import com.lecturesignplatform.checkin.dto.CheckinCreateDTO;
import com.lecturesignplatform.checkin.dto.CheckinQueryDTO;
import com.lecturesignplatform.checkin.entity.CheckinRecord;
import com.lecturesignplatform.checkin.mapper.CheckinRecordMapper;
import com.lecturesignplatform.checkin.port.RegistrationBrief;
import com.lecturesignplatform.checkin.port.RegistrationReadPort;
import com.lecturesignplatform.checkin.port.RegistrationTransitionPort;
import com.lecturesignplatform.checkin.vo.BatchCheckinFailVO;
import com.lecturesignplatform.checkin.vo.BatchCheckinVO;
import com.lecturesignplatform.checkin.vo.CheckinRecordVO;
import com.lecturesignplatform.common.context.LoginUser;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.ResultCode;
import com.lecturesignplatform.registration.support.LectureBrief;
import com.lecturesignplatform.registration.support.LectureQueryPort;
import com.lecturesignplatform.registration.support.UserNamePort;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 签到核销业务（owner: lqk）。
 *
 * <p>只读签到记录列表已落地；自助签到、批量核销、听讲标记三条写链路按依赖倒置编排，
 * 报名域只读摘要与状态推进经 {@link RegistrationReadPort} / {@link RegistrationTransitionPort}
 * 端口调用。本类不注入报名域 Mapper、不直连报名状态机、不写报名表；端口适配 Bean 由报名域（lhg）提供。</p>
 *
 * <p>端口未接通时 {@code ObjectProvider#getIfAvailable()} 为 null，写链路抛 40002 业务提示，
 * 不抛 NPE、不返回 500；接通后业务规则与错误码分支即生效。</p>
 *
 * <p>学生姓名：签到表只存 {@code registration_id}，列表的 {@code userName} 经报名只读端口
 * 映射出 {@code userId} 后，再由 auth 域实现的 {@link UserNamePort} 批量回填（2026-12-17 接通）。</p>
 *
 * @author lqk
 */
@Service
@RequiredArgsConstructor
public class CheckinRecordService {

    /** 签到方式：1 自助签到 2 主讲人手动核销 3 批量核销 */
    private static final int METHOD_SELF = 1;
    private static final int METHOD_BATCH = 3;

    private final CheckinRecordMapper checkinRecordMapper;
    private final ObjectProvider<RegistrationReadPort> registrationReadPortProvider;
    private final ObjectProvider<RegistrationTransitionPort> registrationTransitionPortProvider;
    private final ObjectProvider<LectureQueryPort> lectureQueryPortProvider;
    /** 姓名端口（auth 域实现）；未接通时列表 userName 留空，不阻断签到列表本身 */
    private final ObjectProvider<UserNamePort> userNamePortProvider;

    /**
     * 签到记录分页，可按讲座过滤，按签到时间倒序。
     *
     * <p><b>仅主办方 / 管理员可查</b>：返回行含他人 {@code registrationId} 与 {@code operatorId}，
     * 对任意登录用户开放等于把别人的出勤明细交出去，属越权读取。学生若要查本人签到，
     * 应走"我的报名"详情，而不是这个全站列表接口。</p>
     */
    public PageVO<CheckinRecordVO> page(CheckinQueryDTO query) {
        UserContext.getRequired();
        requireOrganizerOrAdmin();

        // 按学生过滤：签到表只有 registration_id，没有 user_id，必须先经报名域把用户映射成报名单。
        // 映射为空说明该学生名下没有报名单 → 直接返回空页；不能跳过条件，否则退化成返回全站记录。
        List<Long> registrationIds = null;
        if (query.getUserId() != null) {
            registrationIds = requireReadPort().findIdsByUser(query.getUserId());
            if (registrationIds.isEmpty()) {
                return PageVO.of(new ArrayList<>(), 0L, query.safePage(), query.safePageSize());
            }
        }

        LambdaQueryWrapper<CheckinRecord> wrapper = Wrappers.<CheckinRecord>lambdaQuery()
                .eq(query.getLectureId() != null, CheckinRecord::getLectureId, query.getLectureId())
                .in(registrationIds != null, CheckinRecord::getRegistrationId, registrationIds)
                .orderByDesc(CheckinRecord::getCheckinTime);

        Page<CheckinRecord> page = checkinRecordMapper.selectPage(
                new Page<>(query.safePage(), query.safePageSize()), wrapper);

        List<CheckinRecordVO> records = new ArrayList<>(page.getRecords().size());
        for (CheckinRecord record : page.getRecords()) {
            records.add(toVO(record));
        }
        fillUserNames(records, page.getRecords());
        return PageVO.of(records, page.getTotal(), query.safePage(), query.safePageSize());
    }

    /**
     * 回填签到流水的学生姓名：签到记录只有 registrationId，没有 userId，也没有姓名。
     * 先经 {@link RegistrationReadPort#mapByIds} 批量拿报名摘要得到 userId，
     * 再用 auth 域实现的 {@link UserNamePort} 一次 IN 查回姓名——两步都是批量的，不会 N+1。
     * 任一端口未接通时静默跳过，前端有「—」兜底。
     */
    private void fillUserNames(List<CheckinRecordVO> records, List<CheckinRecord> entities) {
        if (records.isEmpty()) {
            return;
        }
        UserNamePort namePort = userNamePortProvider.getIfAvailable();
        RegistrationReadPort readPort = registrationReadPortProvider.getIfAvailable();
        if (namePort == null || readPort == null) {
            return;
        }
        List<Long> registrationIds = entities.stream()
                .map(CheckinRecord::getRegistrationId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (registrationIds.isEmpty()) {
            return;
        }
        Map<Long, RegistrationBrief> briefs = readPort.mapByIds(registrationIds);
        if (briefs == null || briefs.isEmpty()) {
            return;
        }
        List<Long> userIds = briefs.values().stream()
                .map(RegistrationBrief::userId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (userIds.isEmpty()) {
            return;
        }
        Map<Long, String> names = namePort.findRealNames(userIds);
        if (names == null || names.isEmpty()) {
            return;
        }
        for (CheckinRecordVO vo : records) {
            RegistrationBrief brief = briefs.get(vo.getRegistrationId());
            if (brief != null && brief.userId() != null) {
                vo.setUserName(names.get(brief.userId()));
            }
        }
    }

    /**
     * 学生自助签到：定位本人报名单 → 校验报名/重复签到/时间窗 → 写签到记录 → 推进 REGISTERED→CHECKED_IN。
     */
    @Transactional(rollbackFor = Exception.class)
    public void checkin(CheckinCreateDTO dto) {
        LoginUser me = UserContext.getRequired();
        RegistrationReadPort readPort = requireReadPort();
        RegistrationTransitionPort transitionPort = requireTransitionPort();

        RegistrationBrief brief = readPort.findByLectureAndUser(dto.getLectureId(), me.id());
        if (brief == null) {
            throw new BizException(ResultCode.CHECKIN_NOT_REGISTERED);
        }
        if (countByRegistration(brief.id()) > 0) {
            throw new BizException(ResultCode.CHECKIN_DUPLICATE);
        }
        if (!brief.registered()) {
            // 已签到/已听讲/已评价按重复签到提示；候补、取消、未到场、归档按未报名提示
            if (brief.checkedIn() || brief.attended() || "EVALUATED".equals(brief.status())) {
                throw new BizException(ResultCode.CHECKIN_DUPLICATE);
            }
            throw new BizException(ResultCode.CHECKIN_NOT_REGISTERED);
        }
        requireInWindow(dto.getLectureId());
        requireSignCode(dto.getLectureId(), dto.getCheckinCode());

        LocalDateTime now = LocalDateTime.now();
        CheckinRecord record = new CheckinRecord();
        record.setRegistrationId(brief.id());
        record.setLectureId(brief.lectureId());
        record.setCheckinCode(dto.getCheckinCode());
        record.setCheckinTime(now);
        record.setCheckinMethod(METHOD_SELF);
        record.setOperatorId(null);
        checkinRecordMapper.insert(record);

        transitionPort.checkIn(brief.id(), me.id(), operatorType(me), null);
    }

    /**
     * 主讲人/管理员批量核销：逐条校验归属、状态与重复签到；合法条目写记录并推进，
     * 非法条目计入失败明细，不影响其余成功条目。
     */
    @Transactional(rollbackFor = Exception.class)
    public BatchCheckinVO batchCheckin(BatchCheckinDTO dto) {
        LoginUser me = UserContext.getRequired();
        requireOrganizerOrAdmin();
        RegistrationReadPort readPort = requireReadPort();
        RegistrationTransitionPort transitionPort = requireTransitionPort();

        BatchCheckinVO result = new BatchCheckinVO();
        if (dto.getRegistrationIds() == null || dto.getRegistrationIds().isEmpty()) {
            return result;
        }
        Set<Long> seen = new LinkedHashSet<>();
        for (Long registrationId : dto.getRegistrationIds()) {
            if (registrationId == null || !seen.add(registrationId)) {
                continue;
            }
            RegistrationBrief brief = readPort.findById(registrationId);
            if (brief == null || !dto.getLectureId().equals(brief.lectureId())) {
                result.getFailedItems().add(new BatchCheckinFailVO(registrationId, "报名记录不存在或不属于该讲座"));
                continue;
            }
            if (countByRegistration(registrationId) > 0) {
                result.getFailedItems().add(new BatchCheckinFailVO(registrationId, "该报名单已签到"));
                continue;
            }
            if (!brief.registered()) {
                result.getFailedItems().add(new BatchCheckinFailVO(registrationId, "当前报名状态不可核销"));
                continue;
            }

            CheckinRecord record = new CheckinRecord();
            record.setRegistrationId(brief.id());
            record.setLectureId(brief.lectureId());
            record.setCheckinTime(LocalDateTime.now());
            record.setCheckinMethod(METHOD_BATCH);
            record.setOperatorId(me.id());
            checkinRecordMapper.insert(record);

            transitionPort.checkIn(registrationId, me.id(), operatorType(me), "批量核销");
            result.setSuccessCount(result.getSuccessCount() + 1);
        }
        return result;
    }

    /**
     * 主讲人/管理员标记已听讲：CHECKED_IN → ATTENDED。
     */
    @Transactional(rollbackFor = Exception.class)
    public void markAttended(Long registrationId) {
        LoginUser me = UserContext.getRequired();
        requireOrganizerOrAdmin();
        RegistrationReadPort readPort = requireReadPort();
        RegistrationTransitionPort transitionPort = requireTransitionPort();

        RegistrationBrief brief = readPort.findById(registrationId);
        if (brief == null) {
            throw new BizException(ResultCode.REGISTRATION_NOT_FOUND);
        }
        if (!brief.checkedIn()) {
            // 区分「已听过」与「没签到」：前者是重复操作，后者是流程未走到，提示语不能混用
            if (brief.attended() || "EVALUATED".equals(brief.status())) {
                throw new BizException(ResultCode.REGISTRATION_ILLEGAL_TRANSITION, "该报名单已标记过听讲，无需重复操作");
            }
            throw new BizException(ResultCode.REGISTRATION_ILLEGAL_TRANSITION, "尚未签到，不能标记已听讲");
        }
        transitionPort.markAttended(registrationId, me.id(), operatorType(me), null);
    }

    // ==================== 内部辅助 ====================

    private long countByRegistration(Long registrationId) {
        Long count = checkinRecordMapper.selectCount(
                Wrappers.<CheckinRecord>lambdaQuery()
                        .eq(CheckinRecord::getRegistrationId, registrationId));
        return count == null ? 0L : count;
    }

    /** 时间窗校验：讲座端口可用时，当前时间须落在开始与结束之间；端口缺失不阻断（交由报名域状态机兜底）。 */
    private void requireInWindow(Long lectureId) {
        LectureQueryPort port = lectureQueryPortProvider.getIfAvailable();
        if (port == null || lectureId == null) {
            return;
        }
        LectureBrief lecture = port.getBrief(lectureId);
        if (lecture == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        boolean beforeStart = lecture.startTime() != null && now.isBefore(lecture.startTime());
        boolean afterEnd = lecture.endTime() != null && now.isAfter(lecture.endTime());
        if (beforeStart || afterEnd) {
            throw new BizException(ResultCode.CHECKIN_NOT_IN_WINDOW);
        }
    }

    /**
     * 签到码核对：与讲座发布时生成的 {@code sign_code} 严格比对。
     *
     * <p><b>为什么必须做：</b>此前该分支只有 DTO 的 {@code @NotBlank} 兜底，等于任何已报名的人
     * 随便填一串字符都能核销，签到码作为"现场核销凭证"完全失效——这是签到域最严重的错误类型。
     *
     * <p><b>为什么不校验格式：</b>{@code SignCodeGenerator} 产出 {@code LS}+6 位，但历史种子数据
     * （如 {@code QC200101}）与手工下发的码是别的形态。按格式拒绝会把合法数据挡在门外，
     * 所以以库值为唯一依据，形态交给生成侧约束。
     *
     * <p><b>比对口径：</b>{@code trim} + 忽略大小写。码是给人口头传达、手输的，大小写差异
     * 不构成安全边界，但会让现场签到大量失败。
     *
     * <p><b>降级口径与 {@link #requireInWindow} 一致：</b>讲座端口缺失或查不到讲座时不阻断，
     * 交由报名域状态机兜底；但端口可用而 {@code sign_code} 为空时一律拒绝——无码不可核销。
     */
    private void requireSignCode(Long lectureId, String inputCode) {
        LectureQueryPort port = lectureQueryPortProvider.getIfAvailable();
        if (port == null || lectureId == null) {
            return;
        }
        LectureBrief lecture = port.getBrief(lectureId);
        if (lecture == null) {
            return;
        }
        String expected = lecture.signCode();
        if (expected == null || expected.isBlank()) {
            throw new BizException(ResultCode.CHECKIN_CODE_INVALID, "该讲座尚未生成签到码，无法核销");
        }
        String actual = inputCode == null ? "" : inputCode.trim();
        if (!expected.equalsIgnoreCase(actual)) {
            throw new BizException(ResultCode.CHECKIN_CODE_INVALID);
        }
    }

    private void requireOrganizerOrAdmin() {
        Integer roleCode = UserContext.currentRoleCode();
        boolean allowed = roleCode != null
                && (roleCode == Role.ORGANIZER.getCode() || roleCode == Role.ADMIN.getCode());
        if (!allowed) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
    }

    private String operatorType(LoginUser me) {
        Integer roleCode = me.roleCode();
        boolean manager = roleCode != null
                && (roleCode == Role.ORGANIZER.getCode() || roleCode == Role.ADMIN.getCode());
        return manager ? "ADMIN" : "USER";
    }

    private RegistrationReadPort requireReadPort() {
        RegistrationReadPort port = registrationReadPortProvider.getIfAvailable();
        if (port == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "报名域只读端口未就绪，签到功能暂不可用");
        }
        return port;
    }

    private RegistrationTransitionPort requireTransitionPort() {
        RegistrationTransitionPort port = registrationTransitionPortProvider.getIfAvailable();
        if (port == null) {
            throw new BizException(ResultCode.SYSTEM_ERROR, "报名域状态推进端口未就绪，签到功能暂不可用");
        }
        return port;
    }

    private CheckinRecordVO toVO(CheckinRecord record) {
        CheckinRecordVO vo = new CheckinRecordVO();
        vo.setId(record.getId());
        vo.setRegistrationId(record.getRegistrationId());
        vo.setLectureId(record.getLectureId());
        vo.setCheckinCode(record.getCheckinCode());
        vo.setCheckinTime(record.getCheckinTime());
        vo.setCheckinMethod(record.getCheckinMethod());
        vo.setOperatorId(record.getOperatorId());
        // 学生昵称待报名/用户只读端口补齐后回填，当前先置空
        vo.setUserName(null);
        return vo;
    }
}
