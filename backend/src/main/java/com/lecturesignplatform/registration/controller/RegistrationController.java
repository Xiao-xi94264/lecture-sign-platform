package com.lecturesignplatform.registration.controller;

import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.Result;
import com.lecturesignplatform.registration.dto.RegistrationAuditDTO;
import com.lecturesignplatform.registration.dto.RegistrationQueryDTO;
import com.lecturesignplatform.registration.service.RegistrationService;
import com.lecturesignplatform.registration.vo.RegistrationDetailVO;
import com.lecturesignplatform.registration.vo.RegistrationVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 报名接口（9 个，与 docs/api-contract.md 的签名一一对应）。
 * <p>
 * 权限口径：用户只能操作自己的报名单；审核 / 转正 / 未签到取消 / 某讲座报名列表需要
 * 管理员或主讲人身份 —— 前端按钮显隐不替代后端校验，越权用例见 docs/api-test。
 * <p>
 * <b>路径不要写 /api 前缀：</b>{@code server.servlet.context-path} 已经是 {@code /api}，
 * 映射里再写 /api 会变成 {@code /api/api/...}，前端 {@code baseURL: '/api'} 打过来直接 404。
 * Spring 的映射路径一律相对 context-path 书写。
 *
 * @author lhg
 */
@Tag(name = "报名与候补", description = "报名 / 取消 / 候补 / 审核 / 转正")
@RestController
@RequiredArgsConstructor
public class RegistrationController {

    private final RegistrationService registrationService;

    @Operation(summary = "报名", description = "名额满时自动转候补并分配队号；重复报名返回 20003")
    @PostMapping("/lectures/{lectureId}/registrations")
    public Result<RegistrationVO> register(@PathVariable Long lectureId) {
        return Result.ok(registrationService.register(lectureId));
    }

    @Operation(summary = "取消报名", description = "只能取消自己的报名；若原占名额，取消后候补队首自动转正")
    @DeleteMapping("/registrations/{id}")
    public Result<Void> cancel(@PathVariable Long id) {
        registrationService.cancelBySelf(id);
        return Result.ok();
    }

    @Operation(summary = "我的报名", description = "分页，支持状态/讲座/备注关键字过滤")
    @GetMapping("/registrations/mine")
    public Result<PageVO<RegistrationVO>> mine(RegistrationQueryDTO query) {
        return Result.ok(registrationService.mine(query));
    }

    @Operation(summary = "报名详情", description = "含状态时间线与当前身份可执行的动作")
    @GetMapping("/registrations/{id}")
    public Result<RegistrationDetailVO> detail(@PathVariable Long id) {
        return Result.ok(registrationService.detail(id));
    }

    @Operation(summary = "某讲座的报名列表", description = "管理员 / 主讲人查看，已取消的不展示")
    @GetMapping("/lectures/{lectureId}/registrations")
    public Result<PageVO<RegistrationVO>> listByLecture(@PathVariable Long lectureId,
                                                        RegistrationQueryDTO query) {
        return Result.ok(registrationService.listByLecture(lectureId, query));
    }

    @Operation(summary = "审核报名", description = "确认报名有效，记录审核人；只有 REGISTERED 可审核")
    @PatchMapping("/registrations/{id}/approve")
    public Result<RegistrationVO> approve(@PathVariable Long id,
                                          @RequestBody(required = false) RegistrationAuditDTO dto) {
        return Result.ok(registrationService.approve(id, dto));
    }

    @Operation(summary = "候补转正", description = "仅在还有名额时成功，名额满返回 20005")
    @PatchMapping("/registrations/{id}/promote")
    public Result<RegistrationVO> promote(@PathVariable Long id,
                                          @RequestBody(required = false) RegistrationAuditDTO dto) {
        return Result.ok(registrationService.promote(id, dto));
    }

    @Operation(summary = "候补队列", description = "按队号正序，队号 1 为队首")
    @GetMapping("/registrations/waitlist")
    public Result<PageVO<RegistrationVO>> waitlist(RegistrationQueryDTO query) {
        return Result.ok(registrationService.waitlist(query.getLectureId(), query));
    }

    @Operation(summary = "未签到取消", description = "异常分支：讲座开始后仍未签到，由管理员/主讲人触发；定时任务复用同一逻辑")
    @PatchMapping("/registrations/{id}/cancel")
    public Result<Void> markNoShow(@PathVariable Long id,
                                   @RequestBody(required = false) RegistrationAuditDTO dto) {
        registrationService.markNoShow(id, dto);
        return Result.ok();
    }
}