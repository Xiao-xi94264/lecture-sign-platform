package com.lecturesignplatform.auth.controller;

import com.lecturesignplatform.auth.dto.PasswordResetApplyDTO;
import com.lecturesignplatform.auth.dto.PasswordResetQuery;
import com.lecturesignplatform.auth.dto.PasswordResetRejectDTO;
import com.lecturesignplatform.auth.service.PasswordResetService;
import com.lecturesignplatform.auth.vo.PasswordResetVO;
import com.lecturesignplatform.common.result.PageVO;
import com.lecturesignplatform.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 忘记密码：学生提交申请 → 管理员审核 → 重置为初始密码。
 *
 * <p><b>路径分两段，权限靠拦截器 + 服务层双重把关：</b></p>
 * <ul>
 *   <li>{@code /auth/password-reset/**} —— 免登录（白名单），学生登录不进来才能用；</li>
 *   <li>{@code /users/password-resets/**} —— 需要 token，且服务层再判一次管理员，
 *       否则任何登录用户都能调管理接口。</li>
 * </ul>
 */
@Tag(name = "忘记密码", description = "学生提交重置申请，管理员审核并重置为初始密码")
@RestController
@RequiredArgsConstructor
public class PasswordResetController {

    private final PasswordResetService passwordResetService;

    @Operation(summary = "提交密码重置申请", description = "免登录。同一学号存在待审核申请时会拒绝重复提交")
    @PostMapping("/auth/password-reset")
    public Result<PasswordResetVO> apply(@Valid @RequestBody PasswordResetApplyDTO dto) {
        return Result.ok("申请已提交，请等待管理员审核", passwordResetService.apply(dto));
    }

    @Operation(summary = "查询自己最新一条申请", description = "免登录，学生用来确认申请是否已被处理")
    @GetMapping("/auth/password-reset/latest")
    public Result<PasswordResetVO> latest(@RequestParam String studentNo) {
        return Result.ok(passwordResetService.latest(studentNo));
    }

    @Operation(summary = "申请单分页列表", description = "仅管理员；待审核的排在最前")
    @GetMapping("/users/password-resets")
    public Result<PageVO<PasswordResetVO>> page(@Valid PasswordResetQuery query) {
        return Result.ok(passwordResetService.page(query));
    }

    @Operation(summary = "通过并重置为初始密码", description = "仅管理员；返回初始密码明文，由页面提示学生")
    @PostMapping("/users/password-resets/{id}/approve")
    public Result<String> approve(@PathVariable Long id) {
        String initialPassword = passwordResetService.approve(id);
        return Result.ok("已重置为初始密码", initialPassword);
    }

    @Operation(summary = "拒绝申请", description = "仅管理员；拒绝原因会显示在学生的申请记录里")
    @PostMapping("/users/password-resets/{id}/reject")
    public Result<Void> reject(@PathVariable Long id,
                               @RequestBody(required = false) PasswordResetRejectDTO dto) {
        passwordResetService.reject(id, dto == null ? null : dto.getRemark());
        return Result.ok("已拒绝该申请", null);
    }
}