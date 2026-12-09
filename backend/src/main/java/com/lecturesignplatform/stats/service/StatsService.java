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

    /** 占用名额的有效报名状态（与 RegistrationStatus#isOccupyingSeat() 一致） */
    private static final Set<String> VALID_REGISTRATION_STATUSES = Set.of(
            "REGISTERED", "CHECKED_IN", "ATTENDED", "EVALUATED");

    private final StatsMapper statsMapper;
    private final ObjectProvider<LectureQueryPort> lectureQueryPortProvider;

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

        StatsOverviewVO vo = statsMapper.selectOverview(start, end, VALID_REGISTRATION_STATUSES);
        if (vo == null) {
            vo = new StatsOverviewVO();
        }
        vo.setTotalLectures(statsMapper.countLectures());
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
                lectureId, null, null, VALID_REGISTRATION_STATUSES);
        List<LectureStatsVO> checkins = statsMapper.countCheckinsByLecture(
                lectureId, null, null, VALID_REGISTRATION_STATUSES);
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

        List<LectureStatsVO> registrations = statsMapper.countRegistrationsByLecture(
                lectureId, start, end, VALID_REGISTRATION_STATUSES);
        List<LectureStatsVO> checkins = statsMapper.countCheckinsByLecture(
                lectureId, start, end, VALID_REGISTRATION_STATUSES);

        Map<Long, Long> registrationMap = new HashMap<>();
        Set<Long> lectureIds = new HashSet<>();
        for (LectureStatsVO row : registrations) {
            registrationMap.put(row.getLectureId(), row.getRegistrationCount() == null ? 0L : row.getRegistrationCount());
            lectureIds.add(row.getLectureId());
        }
        Map<Long, Long> checkinMap = new HashMap<>();
        for (LectureStatsVO row : checkins) {
            checkinMap.put(row.getLectureId(), row.getCheckinCount() == null ? 0L : row.getCheckinCount());
            lectureIds.add(row.getLectureId());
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
