package com.lecturesignplatform.venue.controller;

import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.venue.dto.SeatClaimDTO;
import com.lecturesignplatform.venue.service.SeatService;
import com.lecturesignplatform.venue.vo.SeatMapVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 学生选座接口。挂在 {@code /lectures/{lectureId}/seats} 下，
 * 因为"座位"永远属于"某一场讲座的某个场地"，离开讲座谈座位没有意义。
 *
 * @author lhg
 */
@Tag(name = "选座", description = "学生自选座位 / 随机分配 / 释放座位")
@RestController
@RequestMapping("/lectures/{lectureId}/seats")
@RequiredArgsConstructor
public class SeatController {

    private final SeatService seatService;

    @Operation(summary = "本场座位图", description = "含「我的座位」标记与已占/可选统计")
    @GetMapping
    public Result<SeatMapVO> seatMap(@PathVariable Long lectureId) {
        return Result.ok(seatService.seatMapOfLecture(lectureId));
    }

    @Operation(summary = "自选座位", description = "仅已报名（占住名额）的同学可选；座位被抢会提示换一个")
    @PostMapping
    public Result<SeatMapVO> claim(@PathVariable Long lectureId,
                                   @Valid @RequestBody SeatClaimDTO dto) {
        return Result.ok("选座成功", seatService.claim(lectureId, dto.getSeatNo()));
    }

    @Operation(summary = "随机分配座位", description = "系统从空位里随机挑一个，适合不想纠结的同学")
    @PostMapping("/random")
    public Result<SeatMapVO> random(@PathVariable Long lectureId) {
        return Result.ok("已为你随机分配座位", seatService.assignRandom(lectureId));
    }

    @Operation(summary = "释放座位", description = "取消占座，报名状态不变，可重新选")
    @DeleteMapping
    public Result<SeatMapVO> release(@PathVariable Long lectureId) {
        return Result.ok("已取消选座", seatService.release(lectureId));
    }
}
