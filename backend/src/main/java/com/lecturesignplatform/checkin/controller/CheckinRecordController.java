package com.lecturesignplatform.checkin.controller;

import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.checkin.dto.CheckinQueryDTO;
import com.lecturesignplatform.checkin.service.CheckinRecordService;
import com.lecturesignplatform.checkin.vo.CheckinRecordVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 签到核销接口（owner: lqk）。
 *
 * <p>路径相对 context-path（已是 {@code /api}），不写 {@code /api} 前缀。
 * 自助签到、批量核销、听讲标记等待报名域状态推进端口补齐后接入。</p>
 *
 * @author lqk
 */
@Tag(name = "签到核销", description = "签到记录查询")
@RestController
@RequiredArgsConstructor
@RequestMapping("/checkins")
public class CheckinRecordController {

    private final CheckinRecordService checkinRecordService;

    @Operation(summary = "签到记录分页", description = "可按讲座 ID 过滤，按签到时间倒序；用户 ID 过滤待报名端口就绪")
    @GetMapping
    public Result<PageVO<CheckinRecordVO>> page(CheckinQueryDTO query) {
        return Result.ok(checkinRecordService.page(query));
    }
}
