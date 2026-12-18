package com.lecturesignplatform.venue.controller;

import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.venue.service.StatsVisualService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 图表数据接口。挂在 {@code /stats/visual} 下，与既有 {@code /stats/overview} 并行，
 * 不改动原有统计接口（避免把 lqk 的卡片口径改坏）。
 *
 * @author lhg
 */
@Tag(name = "可视化统计", description = "饼图 / 条形图所需的聚合数据")
@RestController
@RequestMapping("/stats/visual")
@RequiredArgsConstructor
public class StatsVisualController {

    private final StatsVisualService statsVisualService;

    @Operation(summary = "报名状态分布", description = "饼图数据：各报名状态当前人数，互斥不叠加（REGISTERED 展示为「待签到」，非报名总数）")
    @GetMapping("/status-distribution")
    public Result<List<Map<String, Object>>> statusDistribution() {
        return Result.ok(statsVisualService.statusDistribution());
    }

    @Operation(summary = "各讲座报名与签到", description = "条形图数据：最近 N 场讲座的报名数、签到数、到场率")
    @GetMapping("/checkin-by-lecture")
    public Result<Map<String, Object>> checkinByLecture(
            @Parameter(description = "取最近几场，默认 8") @RequestParam(required = false) Integer limit) {
        return Result.ok(statsVisualService.checkinByLecture(limit));
    }

    @Operation(summary = "场地使用情况", description = "容量、座位数、讲座数、累计报名与使用率")
    @GetMapping("/venue-usage")
    public Result<List<Map<String, Object>>> venueUsage() {
        return Result.ok(statsVisualService.venueUsage());
    }

    @Operation(summary = "签到时间分布", description = "柱状图数据：按小时统计签到人数，看观众几点进场")
    @GetMapping("/checkin-hourly")
    public Result<List<Map<String, Object>>> checkinHourly() {
        return Result.ok(statsVisualService.checkinHourly());
    }
}
