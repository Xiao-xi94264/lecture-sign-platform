package com.lecturesignplatform.venue.controller;

import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.venue.dto.VenueSaveDTO;
import com.lecturesignplatform.venue.service.VenueService;
import com.lecturesignplatform.venue.vo.SeatMapVO;
import com.lecturesignplatform.venue.vo.SeatRouteVO;
import com.lecturesignplatform.venue.vo.VenueRouteVO;
import com.lecturesignplatform.venue.vo.VenueVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 场地、座位图、安全路线接口。
 *
 * <p>权限：查询三种角色都能用（学生要看场地和洗手间路线），
 * 新增/修改/绑定讲座限主办方与管理员，启停/删除限管理员。</p>
 *
 * @author lhg（本次新增）
 */
@Tag(name = "场地与路线", description = "教室/讲堂挑选、座位图、安全进出与洗手间路线")
@RestController
@RequestMapping("/venues")
@RequiredArgsConstructor
public class VenueController {

    private final VenueService venueService;

    @Operation(summary = "场地列表", description = "按容量区间和类型筛选，主办方据此挑一间装得下听众的教室")
    @GetMapping
    public Result<List<VenueVO>> list(
            @Parameter(description = "名称/楼栋/房间号关键字") @RequestParam(required = false) String keyword,
            @Parameter(description = "1 教室 2 讲堂 3 报告厅") @RequestParam(required = false) Integer type,
            @Parameter(description = "最小容量") @RequestParam(required = false) Integer minCapacity,
            @Parameter(description = "最大容量") @RequestParam(required = false) Integer maxCapacity) {
        return Result.ok(venueService.list(keyword, type, minCapacity, maxCapacity));
    }

    @Operation(summary = "场地详情")
    @GetMapping("/{id}")
    public Result<VenueVO> detail(@PathVariable Long id) {
        return Result.ok(venueService.detail(id));
    }

    @Operation(summary = "新增场地", description = "仅主办方与管理员；创建后按容量自动生成座位图")
    @PostMapping
    public Result<VenueVO> create(@Valid @RequestBody VenueSaveDTO dto) {
        return Result.ok("场地创建成功，座位图已生成", venueService.create(dto));
    }

    @Operation(summary = "修改场地", description = "已有座位被占用时不允许改动座位网格")
    @PutMapping("/{id}")
    public Result<VenueVO> update(@PathVariable Long id, @Valid @RequestBody VenueSaveDTO dto) {
        return Result.ok("保存成功", venueService.update(id, dto));
    }

    @Operation(summary = "启用/停用场地", description = "仅管理员")
    @PatchMapping("/{id}/status")
    public Result<Void> changeStatus(@PathVariable Long id,
                                     @RequestParam Integer status) {
        venueService.changeStatus(id, status);
        return Result.ok("操作成功", null);
    }

    @Operation(summary = "删除场地", description = "仅管理员；仍被讲座占用时拒绝")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        venueService.delete(id);
        return Result.ok("已删除", null);
    }

    @Operation(summary = "场地座位图", description = "只读预览：看哪些座位可选/已被选/停用；传 lectureId 则按该场讲座的占座情况着色")
    @GetMapping("/{id}/seats")
    public Result<SeatMapVO> seats(@PathVariable Long id,
                                   @Parameter(description = "讲座 ID，可选：带上它就能看到这场讲座的占座情况")
                                   @RequestParam(required = false) Long lectureId) {
        return Result.ok(venueService.seatMap(id, lectureId));
    }

    @Operation(summary = "某个座位的全部专属路线",
            description = "按所选座位的行列实时计算入场入座 / 退场 / 紧急疏散 / 洗手间四条路线；端点固定为所选座位和一扇门，沿过道与排间空隙走，不横穿其他座位")
    @GetMapping("/lectures/{lectureId}/seat-route")
    public Result<SeatRouteVO> seatRoute(@PathVariable Long lectureId,
                                         @Parameter(description = "座位号，如 A1 / B12")
                                         @RequestParam String seatNo) {
        return Result.ok(venueService.seatRoute(lectureId, seatNo));
    }

    @Operation(summary = "场地路线", description = "入场/入座/退场/紧急疏散/洗手间，不传类型返回全部")
    @GetMapping("/{id}/routes")
    public Result<List<VenueRouteVO>> routes(
            @PathVariable Long id,
            @Parameter(description = "ENTRY / SEAT / EXIT / EMERGENCY / TOILET")
            @RequestParam(required = false) String type) {
        return Result.ok(venueService.routes(id, type));
    }

    @Operation(summary = "按讲座查场地与路线", description = "学生从讲座直接看这场的场地和撤离路线")
    @GetMapping("/lectures/{lectureId}/routes")
    public Result<Map<String, Object>> routesOfLecture(@PathVariable Long lectureId) {
        return Result.ok(venueService.routesOfLecture(lectureId));
    }

    @Operation(summary = "给讲座安排场地", description = "仅主办方（自己的讲座）与管理员；容量不足会被拒绝")
    @PutMapping("/lectures/{lectureId}")
    public Result<VenueVO> bindLecture(@PathVariable Long lectureId,
                                       @RequestParam Long venueId) {
        return Result.ok("场地已安排", venueService.bindLecture(lectureId, venueId));
    }

    @Operation(summary = "讲座当前场地", description = "未安排场地时 data 为 null")
    @GetMapping("/lectures/{lectureId}")
    public Result<VenueVO> venueOfLecture(@PathVariable Long lectureId) {
        return Result.ok(venueService.venueOfLecture(lectureId));
    }
}
