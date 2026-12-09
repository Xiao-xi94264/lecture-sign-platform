package com.lecturesignplatform.checkin.controller;

import com.lecturesignplatform.checkin.service.CheckinRecordService;
import com.lecturesignplatform.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * 听讲标记接口（owner: lqk）。
 *
 * <p>与报名域 Controller 同样不设类级前缀，方法写完整相对路径；
 * 路径 {@code /registrations/{id}/attended} 未被报名域占用，由签到核销侧提供。</p>
 *
 * @author lqk
 */
@Tag(name = "签到核销", description = "标记报名单已听讲")
@RestController
@RequiredArgsConstructor
public class AttendedController {

    private final CheckinRecordService checkinRecordService;

    @Operation(summary = "标记已听讲", description = "主讲人/管理员把已签到报名单推进为已听讲；仅主办方/管理员可操作")
    @PatchMapping("/registrations/{id}/attended")
    public Result<Void> markAttended(@PathVariable("id") Long id) {
        checkinRecordService.markAttended(id);
        return Result.ok();
    }
}
