package com.lecturesignplatform.stats.controller;

import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.stats.dto.StatsRangeQueryDTO;
import com.lecturesignplatform.stats.service.StatsService;
import com.lecturesignplatform.stats.vo.AttendanceRateVO;
import com.lecturesignplatform.stats.vo.LectureStatsVO;
import com.lecturesignplatform.stats.vo.StatsOverviewVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 统计接口（owner: lqk，3 个）。
 *
 * <p>路径相对 context-path（已是 {@code /api}），不再写 {@code /api} 前缀。
 * 全部为只读聚合，不写业务表。</p>
 *
 * @author lqk
 */
@Tag(name = "统计", description = "到场率、单场讲座统计、总览卡片")
@RestController
@RequiredArgsConstructor
@RequestMapping("/stats")
public class StatsController {

    private final StatsService statsService;

    @Operation(summary = "总览统计", description = "讲座/报名/签到/评价数 + 总到场率 + 全站均分，支持日期范围")
    @GetMapping("/overview")
    public Result<StatsOverviewVO> overview(StatsRangeQueryDTO query) {
        return Result.ok(statsService.overview(query));
    }

    @Operation(summary = "单场讲座统计", description = "报名/签到/到场率/评价数/平均分，路径参数为讲座 ID")
    @GetMapping("/lectures/{lectureId}")
    public Result<LectureStatsVO> lectureStats(@PathVariable Long lectureId) {
        return Result.ok(statsService.lectureStats(lectureId));
    }

    @Operation(summary = "各讲座到场率", description = "按讲座聚合到场率，支持讲座 ID 与日期范围过滤")
    @GetMapping("/attendance-rate")
    public Result<List<AttendanceRateVO>> attendanceRate(StatsRangeQueryDTO query) {
        return Result.ok(statsService.attendanceRate(query));
    }
}
