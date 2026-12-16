package com.lecturesignplatform.lecture.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.LectureStatus;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.ResultCode;
import com.lecturesignplatform.lecture.dto.LectureCreateDTO;
import com.lecturesignplatform.lecture.dto.LectureQuery;
import com.lecturesignplatform.lecture.dto.LectureUpdateDTO;
import com.lecturesignplatform.lecture.entity.Lecture;
import com.lecturesignplatform.lecture.mapper.LectureMapper;
import com.lecturesignplatform.lecture.port.UserLookupPort;
import com.lecturesignplatform.lecture.service.CategoryService;
import com.lecturesignplatform.lecture.service.LectureService;
import com.lecturesignplatform.lecture.support.LectureStateMachine;
import com.lecturesignplatform.lecture.support.SignCodeGenerator;
import com.lecturesignplatform.lecture.vo.LectureVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 讲座发布与管理服务实现。
 *
 * <p><b>不标 {@code @Transactional}：</b>每个方法最多一次写库，没有跨表原子性需求。
 * 唯一需要留意的并发点是"两个人同时发布同一场讲座"——这里不做乐观锁，
 * 因为状态机是幂等的：第二次请求发现状态已是 PUBLISHED、目标也是 PUBLISHED，
 * 会直接被状态机判为非法流转并返回 11002。用错误码挡住重复提交比加版本号字段更省事。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LectureServiceImpl implements LectureService {

    private final LectureMapper lectureMapper;
    private final UserLookupPort userLookupPort;
    private final SignCodeGenerator signCodeGenerator;
    private final CategoryService categoryService;

    @Override
    public PageVO<LectureVO> page(LectureQuery query) {
        Long me = UserContext.currentUserId();
        boolean admin = UserContext.isAdmin();

        LambdaQueryWrapper<Lecture> wrapper = Wrappers.<Lecture>lambdaQuery();

        // 可见性按角色分三种，必须用 and(...) 包成一组，否则和后面的关键字条件按 AND 平铺后
        // 会变成 "status>=1 OR (organizer=me AND keyword like ...)"，学生就能搜到别人的草稿。
        //  - 主办方（2）：只看自己的讲座（含草稿），这是"我的讲座管理"，不该出现别人的 30 万场；
        //  - 学生（1）：看全部已发布及以后，草稿一律不可见；
        //  - 管理员（3）：不限制。
        if (!admin) {
            Integer roleCode = UserContext.currentRoleCode();
            if (Integer.valueOf(Role.ORGANIZER.getCode()).equals(roleCode)) {
                wrapper.eq(Lecture::getOrganizerId, me);
            } else {
                wrapper.ge(Lecture::getStatus, LectureStatus.PUBLISHED.getCode());
            }
        }

        if (StringUtils.hasText(query.getKeyword())) {
            String keyword = query.getKeyword().trim();
            wrapper.and(w -> w.like(Lecture::getTitle, keyword)
                    .or().like(Lecture::getSpeaker, keyword)
                    .or().like(Lecture::getLocation, keyword));
        }
        if (query.getStatus() != null) {
            wrapper.eq(Lecture::getStatus, query.getStatus());
        }
        // 时间区间左闭右开：[startFrom 00:00, startTo 次日 00:00)。
        // 直接 eq(startTo) 会让"选 12-07 却查不到 12-07 下午的讲座"，是很常见的低级错
        if (query.getStartFrom() != null) {
            wrapper.ge(Lecture::getStartTime, query.getStartFrom().atStartOfDay());
        }
        if (query.getStartTo() != null) {
            wrapper.lt(Lecture::getStartTime, query.getStartTo().plusDays(1).atStartOfDay());
        }
        if (query.getOrganizerId() != null) {
            wrapper.eq(Lecture::getOrganizerId, query.getOrganizerId());
        }
        // 分类筛选：传具体 ID 走等值（命中 idx_category），传 0 表示"只看未分类"。
        // 用 0 而不是另开一个 boolean 参数，是因为前端下拉里"未分类"就是一个选项，
        // 一个参数既表达"筛选什么"又表达"不筛选"，写起来和用起来都少一层分支
        if (query.getCategoryId() != null) {
            if (query.getCategoryId() == 0L) {
                wrapper.isNull(Lecture::getCategoryId);
            } else {
                wrapper.eq(Lecture::getCategoryId, query.getCategoryId());
            }
        }

        wrapper.orderByDesc(Lecture::getCreateTime).orderByDesc(Lecture::getId);

        IPage<Lecture> result = lectureMapper.selectPage(
                Page.of(query.getPage(), query.getPageSize()), wrapper);

        List<Lecture> records = result.getRecords();
        Map<Long, String> names = lookupOrganizerNames(records);
        Map<Long, String> categoryNames = lookupCategoryNames(records);
        boolean adminOrOwner = admin;
        List<LectureVO> vos = records.stream()
                .map(lecture -> LectureVO.of(lecture,
                        names.get(lecture.getOrganizerId()),
                        categoryNames.get(lecture.getCategoryId()),
                        adminOrOwner || isOwner(lecture)))
                .toList();
        return PageVO.of(vos, result.getTotal(), result.getCurrent(), result.getSize());
    }

    @Override
    public LectureVO detail(Long id) {
        Lecture lecture = lectureMapper.selectById(id);
        if (lecture == null) {
            throw new BizException(ResultCode.LECTURE_NOT_FOUND);
        }
        // 草稿对非本人不可见。这里返回"不存在"而不是 40004，避免泄露"有这么一场草稿"
        if (isDraft(lecture) && !canOperate(lecture)) {
            throw new BizException(ResultCode.LECTURE_NOT_FOUND);
        }
        return toVO(lecture);
    }

    @Override
    public LectureVO create(LectureCreateDTO dto) {
        requireOrganizerOrAdmin();
        assertTimeRange(dto.getStartTime(), dto.getEndTime());
        assertCategoryExists(dto.getCategoryId());

        Lecture lecture = new Lecture();
        lecture.setTitle(dto.getTitle().trim());
        lecture.setSpeaker(dto.getSpeaker().trim());
        lecture.setSpeakerTitle(dto.getSpeakerTitle());
        lecture.setOrganizerId(UserContext.currentUserId());
        lecture.setCategoryId(dto.getCategoryId());
        lecture.setLocation(dto.getLocation().trim());
        lecture.setStartTime(dto.getStartTime());
        lecture.setEndTime(dto.getEndTime());
        // 0 或空都表示不限名额，统一落 0，避免出现 NULL 让报名域判空
        lecture.setCapacity(dto.getCapacity() == null ? 0 : dto.getCapacity());
        lecture.setStatus(LectureStatus.DRAFT.getCode());
        lecture.setCoverUrl(dto.getCoverUrl());
        lecture.setDescription(dto.getDescription());
        lectureMapper.insert(lecture);

        log.info("新建讲座 id={} title={} organizer={}",
                lecture.getId(), lecture.getTitle(), lecture.getOrganizerId());
        return toVO(lecture);
    }

    @Override
    public LectureVO update(Long id, LectureUpdateDTO dto) {
        Lecture lecture = getOwned(id);
        LectureStatus current = requireStatus(lecture);
        if (!current.canEdit()) {
            throw new BizException(ResultCode.LECTURE_STATUS_ILLEGAL,
                    "「" + current.getDesc() + "」状态不允许编辑讲座信息");
        }

        // 时间要合并后校验：只改 startTime 时也必须保证它仍早于库里的 endTime
        LocalDateTime start = dto.getStartTime() != null ? dto.getStartTime() : lecture.getStartTime();
        LocalDateTime end = dto.getEndTime() != null ? dto.getEndTime() : lecture.getEndTime();
        assertTimeRange(start, end);

        LambdaUpdateWrapper<Lecture> update = Wrappers.<Lecture>lambdaUpdate().eq(Lecture::getId, id);
        boolean touched = false;
        if (dto.getTitle() != null) {
            update.set(Lecture::getTitle, dto.getTitle().trim());
            touched = true;
        }
        if (dto.getSpeaker() != null) {
            update.set(Lecture::getSpeaker, dto.getSpeaker().trim());
            touched = true;
        }
        if (dto.getSpeakerTitle() != null) {
            update.set(Lecture::getSpeakerTitle, dto.getSpeakerTitle());
            touched = true;
        }
        if (dto.getCategoryId() != null) {
            // 0 是"清空分类"的哨兵值，与列表筛选 GET /lectures?categoryId=0（只看未分类）
            // 共用同一个约定。没有它就无法表达"把分类改回未分类"——
            // null 已经被"不修改"的语义占用了。
            if (dto.getCategoryId() == 0L) {
                update.set(Lecture::getCategoryId, null);
                touched = true;
            } else {
                // 先校验分类存在，让它以 11005 返回；否则不存在的 id 会撞物理外键，
                // 抛成 DataIntegrityViolationException → 前端只看到 40002「系统繁忙」
                assertCategoryExists(dto.getCategoryId());
                update.set(Lecture::getCategoryId, dto.getCategoryId());
                touched = true;
            }
        }
        if (dto.getLocation() != null) {
            update.set(Lecture::getLocation, dto.getLocation().trim());
            touched = true;
        }
        if (dto.getStartTime() != null) {
            update.set(Lecture::getStartTime, dto.getStartTime());
            touched = true;
        }
        if (dto.getEndTime() != null) {
            update.set(Lecture::getEndTime, dto.getEndTime());
            touched = true;
        }
        if (dto.getCapacity() != null) {
            update.set(Lecture::getCapacity, dto.getCapacity());
            touched = true;
        }
        if (dto.getCoverUrl() != null) {
            update.set(Lecture::getCoverUrl, dto.getCoverUrl());
            touched = true;
        }
        if (dto.getDescription() != null) {
            update.set(Lecture::getDescription, dto.getDescription());
            touched = true;
        }

        if (!touched) {
            return toVO(lecture);
        }

        // 走 update(null, wrapper) 不会触发 MetaObjectHandler.updateFill，必须手工补
        update.set(Lecture::getUpdateTime, LocalDateTime.now());
        lectureMapper.update(null, update);
        log.info("修改讲座 id={} operator={}", id, UserContext.currentUserId());
        return toVO(lectureMapper.selectById(id));
    }

    @Override
    public LectureVO changeStatus(Long id, Integer targetStatus) {
        Lecture lecture = getOwned(id);
        LectureStatus target = LectureStatus.ofNullable(targetStatus);
        LectureStateMachine.assertCanTransition(lecture.getStatus(), target);

        LambdaUpdateWrapper<Lecture> update = Wrappers.<Lecture>lambdaUpdate().eq(Lecture::getId, id);

        if (target == LectureStatus.PUBLISHED) {
            // 开始时间已过的讲座没有"发布"的意义：学生报名入口一开就已经过期，
            // 只会给出一场永远报不上名的讲座
            if (lecture.getStartTime() == null || !lecture.getStartTime().isAfter(LocalDateTime.now())) {
                throw new BizException(ResultCode.PARAM_ERROR, "开始时间已过，无法发布，请先修改讲座时间");
            }
            // 签到码在首次发布时生成。重新发布（例如先归档失败后重来）时沿用旧码，
            // 避免已经印在签到二维码上的码失效
            if (!StringUtils.hasText(lecture.getSignCode())) {
                String signCode = signCodeGenerator.generate(id);
                update.set(Lecture::getSignCode, signCode);
                lecture.setSignCode(signCode);
            }
        }

        update.set(Lecture::getStatus, target.getCode());
        update.set(Lecture::getUpdateTime, LocalDateTime.now());
        lectureMapper.update(null, update);

        log.info("讲座状态流转 id={} {} -> {} operator={}", id,
                LectureStatus.ofNullable(lecture.getStatus()), target, UserContext.currentUserId());

        // 用重新查库的结果返回，保证前端拿到的是最终状态（含 update_time）
        return toVO(lectureMapper.selectById(id));
    }

    @Override
    public void delete(Long id) {
        Lecture lecture = getOwned(id);
        LectureStatus current = requireStatus(lecture);
        if (current != LectureStatus.DRAFT) {
            // 只允许删草稿。草稿不可能有报名记录，因此这里不需要反向调用报名域
            // 查"有没有人报名"（ResultCode.LECTURE_HAS_REGISTRATION 11004 留作
            // 将来放开"删已发布讲座"时使用）
            throw new BizException(ResultCode.LECTURE_STATUS_ILLEGAL,
                    "只有草稿状态的讲座可以删除，当前为「" + current.getDesc() + "」");
        }
        lectureMapper.deleteById(id);
        log.info("逻辑删除讲座 id={} operator={}", id, UserContext.currentUserId());
    }

    // ==================== 内部辅助 ====================

    /**
     * 取讲座并校验操作权：不存在抛 11001，非本人且非管理员抛 40004。
     *
     * <p>写操作统一走这个方法，"存在性"和"归属"两件事就不会有人漏判其中一项。</p>
     */
    private Lecture getOwned(Long id) {
        Lecture lecture = lectureMapper.selectById(id);
        if (lecture == null) {
            throw new BizException(ResultCode.LECTURE_NOT_FOUND);
        }
        if (!canOperate(lecture)) {
            throw new BizException(ResultCode.FORBIDDEN, "只能操作自己创建的讲座");
        }
        return lecture;
    }

    private boolean canOperate(Lecture lecture) {
        return UserContext.isAdmin() || isOwner(lecture);
    }

    private boolean isOwner(Lecture lecture) {
        return Objects.equals(UserContext.currentUserId(), lecture.getOrganizerId());
    }

    private boolean isDraft(Lecture lecture) {
        return LectureStatus.ofNullable(lecture.getStatus()) == LectureStatus.DRAFT;
    }

    private LectureStatus requireStatus(Lecture lecture) {
        LectureStatus status = LectureStatus.ofNullable(lecture.getStatus());
        if (status == null) {
            throw new BizException(ResultCode.LECTURE_STATUS_ILLEGAL, "讲座状态数据异常，请联系管理员");
        }
        return status;
    }

    /** 学生不能建讲座；主办方与管理员可以 */
    private void requireOrganizerOrAdmin() {
        Set<Integer> allowed = Set.of(Role.ORGANIZER.getCode(), Role.ADMIN.getCode());
        if (!allowed.contains(UserContext.currentRoleCode())) {
            throw new BizException(ResultCode.FORBIDDEN, "只有主办方或管理员可以发布讲座");
        }
    }

    private void assertTimeRange(LocalDateTime start, LocalDateTime end) {
        if (start == null || end == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "请选择开始时间与结束时间");
        }
        if (!end.isAfter(start)) {
            throw new BizException(ResultCode.PARAM_ERROR, "结束时间必须晚于开始时间");
        }
    }

    /** 收藏单条讲座为 VO（补主办方姓名、分类名 + 判定可见性） */
    private LectureVO toVO(Lecture lecture) {
        Map<Long, String> names = lookupOrganizerNames(List.of(lecture));
        Map<Long, String> categoryNames = lookupCategoryNames(List.of(lecture));
        return LectureVO.of(lecture,
                names.get(lecture.getOrganizerId()),
                categoryNames.get(lecture.getCategoryId()),
                canOperate(lecture));
    }

    /**
     * 校验分类 ID 存在。
     *
     * <p>不校验就落库的后果不是"数据不一致"这么抽象：{@code lecture.category_id}
     * 上有物理外键，插入会直接抛 SQL 异常，被全局异常处理器兜成 40002「系统繁忙」。
     * 用户看到的是"系统挂了"，实际只是选了个不存在的分类。</p>
     *
     * @param categoryId 允许为 null（未分类）
     */
    private void assertCategoryExists(Long categoryId) {
        if (categoryId == null) {
            return;
        }
        if (categoryService.findNames(List.of(categoryId)).isEmpty()) {
            throw new BizException(ResultCode.CATEGORY_NOT_FOUND);
        }
    }

    /**
     * 批量取主办方姓名，避免每行一次查询。
     *
     * <p>去重后调用：一页 10 条讲座常常只有 2~3 个主办方，按原始行数查等于浪费。</p>
     */
    private Map<Long, String> lookupOrganizerNames(List<Lecture> lectures) {
        if (lectures == null || lectures.isEmpty()) {
            return new HashMap<>(0);
        }
        List<Long> organizerIds = lectures.stream()
                .map(Lecture::getOrganizerId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        return new HashMap<>(userLookupPort.findRealNames(organizerIds));
    }

    /**
     * 批量取分类名称，避免每行一次查询。
     *
     * <p>分类是字典表（6 行），哪怕一页全是不同分类，也就是一次 {@code selectBatchIds}。</p>
     */
    private Map<Long, String> lookupCategoryNames(List<Lecture> lectures) {
        if (lectures == null || lectures.isEmpty()) {
            return new HashMap<>(0);
        }
        List<Long> categoryIds = lectures.stream()
                .map(Lecture::getCategoryId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        return new HashMap<>(categoryService.findNames(categoryIds));
    }
}
