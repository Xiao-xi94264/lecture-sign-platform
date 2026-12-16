package com.lecturesignplatform.stats.service;

import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import com.lecturesignplatform.registration.support.LectureBrief;
import com.lecturesignplatform.registration.support.LectureQueryPort;
import com.lecturesignplatform.stats.dto.StatsRangeQueryDTO;
import com.lecturesignplatform.stats.mapper.StatsMapper;
import com.lecturesignplatform.stats.vo.AttendanceRateVO;
import com.lecturesignplatform.stats.vo.LectureStatsVO;
import com.lecturesignplatform.stats.vo.StatsOverviewVO;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 统计聚合业务（owner: lqk）。
 *
 * <p>只读 {@code registration} / {@code checkin_record} / {@code feedback} / {@code lecture}
 * 四张表做聚合，不写任何业务表，也不注入别的域的 Mapper；讲座标题经
 * {@link LectureQueryPort} 端口回填，避免直接依赖 lecture 域实现。</p>
 *
 * <p>口径约定：</p>
 * <ul>
 *   <li>到场率 = 签到人数 / 有效报名人数；有效报名剔除候补、已取消、未到场、已归档；</li>
 *   <li>分母为 0 时到场率返回 0，不返回 null；</li>
 *   <li>到场率保留两位小数，平均评分保留一位小数；</li>
 *   <li>统计只做只读聚合，状态口径与 {@code RegistrationStatus#isOccupyingSeat()} 对齐。</li>
 * </ul>
 *
 * @author lqk
 */
@Service
@RequiredArgsConstructor
public class StatsService {

    /**
     * 计入「报名人数」的状态集合。
     *
     * <p>比 {@code RegistrationStatus#isOccupyingSeat()} 多一个 NO_SHOW，原因是口径不同：
     * isOccupyingSeat 回答"这个座位现在还被占着吗"（讲座结束后 NO_SHOW 不再占座），
     * 而到场率的分母要回答"当初有多少人真的报上了名" —— 报了名却没来的人，
     * 恰恰是到场率要考核的对象。若把 NO_SHOW 从分母剔除，到场率会永远趋近 100%，
     * 这一列也就失去意义。候补、已取消、已归档仍然不计入。</p>
     */
    private static final Set<String> VALID_REGISTRATION_STATUSES = Set.of(
            "REGISTERED", "CHECKED_IN", "ATTENDED", "EVALUATED", "NO_SHOW");

    private final StatsMapper statsMapper;
    private final ObjectProvider<LectureQueryPort> lectureQueryPortProvider;
    /** 到场率柱状图默认返回的讲座场数（按报名数倒序截断） */
    private static final int DEFAULT_ATTENDANCE_LIMIT = 15;
    /** 总览卡片走 Redis 缓存：百万级报名表的全量聚合 8 秒级，卡片数字容忍 1 分钟延迟 */
    private final com.lecturesignplatform.common.cache.RedisCacheHelper cache;

    /**
     * 统计页仅主办方 / 管理员可访问。后端二次角色校验，前端路由守卫不能替代；
     * 学生（role 1）直接调统计接口一律按无权限拒绝（40004）。
     */
    private void requireOrganizerOrAdmin() {
        Integer roleCode = UserContext.currentRoleCode();
        boolean allowed = Integer.valueOf(Role.ORGANIZER.getCode()).equals(roleCode)
                || Integer.valueOf(Role.ADMIN.getCode()).equals(roleCode);
        if (!allowed) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
    }

    /**
     * 总览卡片：讲座数、有效报名、签到、评价、总到场率、全站均分。
     */
    public StatsOverviewVO overview(StatsRangeQueryDTO query) {
        requireOrganizerOrAdmin();
        validateRange(query);
        LocalDate start = query == null ? null : query.getStartDate();
        LocalDate end = query == null ? null : query.getEndDate();

        // 主办方只看自己名下：总览卡片等于「我的讲座 / 我的报名 / 我的签到 / 我的到场率」，
        // 不能把全站的 30 万场、91 万报名摊到一个老师头上，那对他没有任何意义。
        Long scopeId = currentOrganizerScope();

        // 总览要扫整张报名表（120 万行），缓冲池掉回默认值时冷查询 20 秒以上，前端 15 秒就超时；
        // 卡片数字容忍几分钟延迟，所以 TTL 给到 10 分钟，并由预热任务每 2 分钟刷新，保证常态命中。
        String key = "stats:overview:" + (scopeId == null ? "all" : "org" + scopeId)
                + ":" + (start == null ? "all" : start) + ":" + (end == null ? "all" : end);
        return cache.getOrLoad(key, java.time.Duration.ofMinutes(10),
                new com.fasterxml.jackson.core.type.TypeReference<StatsOverviewVO>() { },
                () -> overviewFromDb(start, end, scopeId));
    }

    /**
     * 当前登录者的数据范围：主办方返回自己的 userId（只看自己名下的讲座），
     * 管理员返回 null（全站）。学生已在 {@code requireOrganizerOrAdmin} 被拦住。
     */
    private Long currentOrganizerScope() {
        Integer roleCode = UserContext.currentRoleCode();
        if (Integer.valueOf(Role.ORGANIZER.getCode()).equals(roleCode)) {
            Long me = UserContext.currentUserId();
            return me != null ? me : -1L;
        }
        return null;
    }

    /**
     * 供定时预热任务调用：绕开登录态里的角色校验（定时任务没有请求上下文），只刷全站（不限日期）的总览缓存。
     */
    public void warmOverviewCache() {
        // TTL 剩不到 3 分钟就提前重算覆盖，别等真的过期：过期那一刻的请求要自己扛一分多钟的冷查询。
        cache.getOrRefresh("stats:overview:all:all:all", java.time.Duration.ofMinutes(10),
                java.time.Duration.ofMinutes(3),
                new com.fasterxml.jackson.core.type.TypeReference<StatsOverviewVO>() { },
                () -> overviewFromDb(null, null, null));
    }

    /** 供定时预热任务调用：刷新默认参数下的到场率缓存。 */
    public void warmAttendanceRateCache() {
        String key = "stats:attendance-rate:all:all:all:" + DEFAULT_ATTENDANCE_LIMIT;
        cache.getOrRefresh(key, java.time.Duration.ofMinutes(5), java.time.Duration.ofSeconds(90),
                new com.fasterxml.jackson.core.type.TypeReference<List<AttendanceRateVO>>() { },
                () -> attendanceRateFromDb(null, null, null, DEFAULT_ATTENDANCE_LIMIT, null));
    }

    private StatsOverviewVO overviewFromDb(LocalDate start, LocalDate end, Long organizerId) {
        StatsOverviewVO vo = statsMapper.selectOverview(start, end, VALID_REGISTRATION_STATUSES, organizerId);
        if (vo == null) {
            vo = new StatsOverviewVO();
        }
        // 全站口径用 countLectures()（走 lecture 表覆盖索引，比子查询轻）；主办方口径 SQL 里已按 organizer_id 算好。
        if (organizerId == null) {
            vo.setTotalLectures(statsMapper.countLectures());
        } else if (vo.getTotalLectures() == null) {
            vo.setTotalLectures(0L);
        }
        vo.setAttendanceRate(rate(vo.getTotalCheckins(), vo.getTotalRegistrations()));
        vo.setAvgScore(safeScore(vo.getAvgScore()));
        return vo;
    }

    /**
     * 单场讲座统计：报名数、签到数、到场率、评价数、平均分。
     */
    public LectureStatsVO lectureStats(Long lectureId) {
        requireOrganizerOrAdmin();
        if (lectureId == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "讲座 ID 不能为空");
        }

        List<LectureStatsVO> registrations = statsMapper.countRegistrationsByLecture(
                lectureId, null, null, VALID_REGISTRATION_STATUSES, null, null, false);
        List<LectureStatsVO> checkins = statsMapper.countCheckinsByLecture(
                lectureId, null, null, VALID_REGISTRATION_STATUSES, null, null);
        List<LectureStatsVO> feedbacks = statsMapper.countFeedbacksByLecture(lectureId, null, null);

        long registrationCount = firstCount(registrations, LectureStatsVO::getRegistrationCount);
        long checkinCount = firstCount(checkins, LectureStatsVO::getCheckinCount);
        long feedbackCount = firstCount(feedbacks, LectureStatsVO::getFeedbackCount);
        BigDecimal avgScore = firstScore(feedbacks);

        LectureStatsVO vo = new LectureStatsVO();
        vo.setLectureId(lectureId);
        vo.setRegistrationCount(registrationCount);
        vo.setCheckinCount(checkinCount);
        vo.setAttendanceRate(rate(checkinCount, registrationCount));
        vo.setFeedbackCount(feedbackCount);
        vo.setAvgScore(safeScore(avgScore));
        vo.setLectureTitle(resolveTitle(lectureId));
        return vo;
    }

    /**
     * 各讲座到场率列表（柱状图用），可按讲座与日期范围过滤。
     */
    public List<AttendanceRateVO> attendanceRate(StatsRangeQueryDTO query) {
        requireOrganizerOrAdmin();
        validateRange(query);
        LocalDate start = query == null ? null : query.getStartDate();
        LocalDate end = query == null ? null : query.getEndDate();
        Long lectureId = query == null ? null : query.getLectureId();

        // 百万级数据下原来是「全部 30 万场讲座都取回来 → 再 30 万次 IN 查询补标题」，实测 32 秒。
        // 柱状图一屏最多十几根柱子，所以直接在 SQL 里按报名数倒序截断取前 N 场，
        // 签到数也同样只查这 N 场（命中 idx_chk_lecture_time），耗时不随总场次增长。
        int limit = query != null && query.getLimit() != null && query.getLimit() > 0
                ? Math.min(query.getLimit(), 50) : DEFAULT_ATTENDANCE_LIMIT;

        // 主办方只看自己讲座的到场率，否则柱状图里全是别人的讲座，对"我这几场到得怎么样"毫无帮助
        Long scopeId = currentOrganizerScope();

        // 即便只在 SQL 里截断前 N 场，GROUP BY 仍要扫 120 万行报名（4~5 秒）；
        // 图表数据容忍几分钟延迟，套一层 Redis 缓存，命中后 10ms 级。
        String cacheKey = "stats:attendance-rate:" + (scopeId == null ? "all" : "org" + scopeId) + ":"
                + (lectureId == null ? "all" : lectureId) + ":"
                + (start == null ? "all" : start) + ":" + (end == null ? "all" : end) + ":" + limit;
        return cache.getOrLoad(cacheKey, java.time.Duration.ofMinutes(5),
                new com.fasterxml.jackson.core.type.TypeReference<List<AttendanceRateVO>>() { },
                () -> attendanceRateFromDb(lectureId, start, end, limit, scopeId));
    }

    private List<AttendanceRateVO> attendanceRateFromDb(Long lectureId, LocalDate start, LocalDate end,
                                                        int limit, Long organizerId) {
        List<LectureStatsVO> registrations;
        if (organizerId != null && lectureId == null) {
            // 主办方：取「最近 N 场」，按讲座开始时间倒序
            registrations = statsMapper.countOwnRecentRegistrations(
                    organizerId, start, end, VALID_REGISTRATION_STATUSES, limit);
        } else {
            registrations = statsMapper.countRegistrationsByLecture(
                    lectureId, start, end, VALID_REGISTRATION_STATUSES, lectureId == null ? limit : null,
                    organizerId, lectureId == null);
        }

        Set<Long> lectureIds = new HashSet<>();
        Map<Long, Long> registrationMap = new HashMap<>();
        for (LectureStatsVO row : registrations) {
            registrationMap.put(row.getLectureId(), row.getRegistrationCount() == null ? 0L : row.getRegistrationCount());
            lectureIds.add(row.getLectureId());
        }

        List<LectureStatsVO> checkins = lectureIds.isEmpty()
                ? List.of()
                : statsMapper.countCheckinsByLecture(
                        lectureId, start, end, VALID_REGISTRATION_STATUSES, lectureIds, organizerId);
        Map<Long, Long> checkinMap = new HashMap<>();
        for (LectureStatsVO row : checkins) {
            checkinMap.put(row.getLectureId(), row.getCheckinCount() == null ? 0L : row.getCheckinCount());
        }

        Map<Long, LectureBrief> briefs = briefs(lectureIds);
        List<AttendanceRateVO> result = new ArrayList<>(lectureIds.size());
        for (Long id : lectureIds) {
            long registrationCount = registrationMap.getOrDefault(id, 0L);
            long checkinCount = checkinMap.getOrDefault(id, 0L);
            AttendanceRateVO vo = new AttendanceRateVO();
            vo.setLectureId(id);
            vo.setRegistrationCount(registrationCount);
            vo.setCheckinCount(checkinCount);
            vo.setAttendanceRate(rate(checkinCount, registrationCount));
            vo.setLectureTitle(titleOf(briefs.get(id), id));
            result.add(vo);
        }
        return result;
    }

    // ==================================================================
    // 内部工具
    // ==================================================================

    /** 到场率：签到 / 有效报名 × 100，保留两位；分母为 0 返回 0。 */
    private BigDecimal rate(Long checkins, Long registrations) {
        long checkin = checkins == null ? 0L : checkins;
        long registration = registrations == null ? 0L : registrations;
        if (registration <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return BigDecimal.valueOf(checkin)
                .multiply(BigDecimal.valueOf(100))
                .divide(BigDecimal.valueOf(registration), 2, RoundingMode.HALF_UP);
    }

    /** 均分兜底：null 返回 0，保留一位。 */
    private BigDecimal safeScore(BigDecimal avgScore) {
        if (avgScore == null) {
            return BigDecimal.ZERO.setScale(1, RoundingMode.HALF_UP);
        }
        return avgScore.setScale(1, RoundingMode.HALF_UP);
    }

    private void validateRange(StatsRangeQueryDTO query) {
        if (query != null && query.getStartDate() != null && query.getEndDate() != null
                && query.getStartDate().isAfter(query.getEndDate())) {
            throw new BizException(ResultCode.STATS_RANGE_ILLEGAL, "统计起始日期不能晚于截止日期");
        }
    }

    private long firstCount(List<LectureStatsVO> rows, java.util.function.Function<LectureStatsVO, Long> getter) {
        if (rows == null || rows.isEmpty()) {
            return 0L;
        }
        Long value = getter.apply(rows.get(0));
        return value == null ? 0L : value;
    }

    private BigDecimal firstScore(List<LectureStatsVO> rows) {
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        return rows.get(0).getAvgScore();
    }

    private Map<Long, LectureBrief> briefs(Set<Long> lectureIds) {
        LectureQueryPort port = lectureQueryPortProvider.getIfAvailable();
        if (port == null || lectureIds == null || lectureIds.isEmpty()) {
            return Map.of();
        }
        return port.mapByIds(lectureIds);
    }

    private String resolveTitle(Long lectureId) {
        LectureBrief brief = briefs(Set.of(lectureId)).get(lectureId);
        return titleOf(brief, lectureId);
    }

    private String titleOf(LectureBrief brief, Long lectureId) {
        if (brief != null && brief.title() != null && !brief.title().isBlank()) {
            return brief.title();
        }
        return "讲座 " + lectureId;
    }
}
