package com.lecturesignplatform.checkin.controller;

import com.lecturesignplatform.checkin.dto.BatchCheckinDTO;
import com.lecturesignplatform.checkin.dto.CheckinCreateDTO;
import com.lecturesignplatform.checkin.dto.CheckinQueryDTO;
import com.lecturesignplatform.checkin.service.CheckinRecordService;
import com.lecturesignplatform.checkin.vo.BatchCheckinVO;
import com.lecturesignplatform.checkin.vo.CheckinRecordVO;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 签到核销接口（owner: lqk）。
 *
 * <p>路径相对 context-path（已是 {@code /api}），不写 {@code /api} 前缀。
 * 写链路经报名域只读/推进端口编排，端口适配 Bean 由报名域（lhg）提供，未接通时返回业务提示。</p>
 *
 * @author lqk
 */
@Tag(name = "签到核销", description = "自助签到、批量核销、签到记录查询")
@RestController
@RequiredArgsConstructor
@RequestMapping("/checkins")
public class CheckinRecordController {

    private final CheckinRecordService checkinRecordService;

    @Operation(summary = "签到记录分页", description = "仅主办方/管理员可查（返回行含他人报名单号与操作人，对学生开放属越权读取）；可按讲座 ID 过滤，或按 userId 经报名域端口映射为报名单后过滤")
    @GetMapping
    public Result<PageVO<CheckinRecordVO>> page(CheckinQueryDTO query) {
        return Result.ok(checkinRecordService.page(query));
    }

    @Operation(summary = "学生自助签到", description = "定位本人报名单，校验报名状态、重复签到与签到时间窗后写签到记录并推进报名状态")
    @PostMapping
    public Result<Void> checkin(@Valid @RequestBody CheckinCreateDTO dto) {
        checkinRecordService.checkin(dto);
        return Result.ok();
    }

    @Operation(summary = "主讲人/管理员批量核销", description = "逐条校验归属、状态与重复签到，合法条目核销，非法条目计入失败明细；仅主办方/管理员可操作")
    @PostMapping("/batch")
    public Result<BatchCheckinVO> batchCheckin(@Valid @RequestBody BatchCheckinDTO dto) {
        return Result.ok(checkinRecordService.batchCheckin(dto));
    }
}
