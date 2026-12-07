package com.lecturesignplatform.auth.controller;

import com.lecturesignplatform.auth.dto.LoginDTO;
import com.lecturesignplatform.auth.dto.PasswordDTO;
import com.lecturesignplatform.auth.dto.ProfileUpdateDTO;
import com.lecturesignplatform.auth.dto.RegisterDTO;
import com.lecturesignplatform.auth.service.AuthService;
import com.lecturesignplatform.auth.vo.LoginVO;
import com.lecturesignplatform.auth.vo.UserVO;
import com.lecturesignplatform.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 账号与权限接口（owner: zjx）。
 *
 * <p><b>路径不含 {@code /api}：</b>后端 context-path 已是 {@code /api}，
 * 前端 {@code api/auth.js} 里写的也是 {@code /auth/xxx}，
 * 两边都不要再加一层，否则真实路径会变成 {@code /api/api/auth/xxx}。</p>
 *
 * <p>白名单配置见 {@code WebMvcConfig#addInterceptors}：
 * {@code /auth/login} 与 {@code /auth/register} 免登录，其余四个需要 token。</p>
 */
@Tag(name = "账号与权限", description = "登录、注册、个人信息、密码")
@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;

    @Operation(summary = "登录", description = "返回 JWT 与用户信息，前端存 token 后每次请求带 Authorization: Bearer <token>")
    @PostMapping("/login")
    public Result<LoginVO> login(@Valid @RequestBody LoginDTO dto) {
        return Result.ok(authService.login(dto));
    }

    @Operation(summary = "自助注册", description = "仅学生角色；角色码由服务端固定写入，不从请求体读取")
    @PostMapping("/register")
    public Result<UserVO> register(@Valid @RequestBody RegisterDTO dto) {
        return Result.ok("注册成功，请使用新账号登录", authService.register(dto));
    }

    @Operation(summary = "当前登录用户", description = "前端刷新页面后用它校验 token 是否仍有效，同时同步角色与昵称")
    @GetMapping("/me")
    public Result<UserVO> me() {
        return Result.ok(authService.currentUser());
    }

    @Operation(summary = "修改个人资料", description = "只允许改姓名/学院/班级/手机号/邮箱/头像；字段为 null 表示不修改")
    @PutMapping("/me")
    public Result<UserVO> updateMe(@Valid @RequestBody ProfileUpdateDTO dto) {
        return Result.ok("保存成功", authService.updateProfile(dto));
    }

    @Operation(summary = "修改密码", description = "需校验原密码；改成功后前端应清本地登录态并重新登录")
    @PutMapping("/password")
    public Result<Void> changePassword(@Valid @RequestBody PasswordDTO dto) {
        authService.changePassword(dto);
        return Result.ok("密码修改成功，请重新登录", null);
    }

    @Operation(summary = "退出登录", description = "无状态 JWT，服务端不吊销凭证；前端清掉本地 token 即完成退出")
    @PostMapping("/logout")
    public Result<Void> logout() {
        authService.logout();
        return Result.ok();
    }
}
