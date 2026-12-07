package com.lecturesignplatform.auth.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录出参。
 *
 * <p>结构与前端 {@code stores/user.js} 严格对齐：{@code data.token} 与
 * {@code data.userInfo}，多一层或少一层前端都会在登录后报"登录响应缺少 token"。
 * 改字段名必须同步改 {@code frontend/src/stores/user.js}。</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "登录结果")
public class LoginVO {

    @Schema(description = "JWT，前端存 localStorage 并在 Authorization 头里带 Bearer 前缀")
    private String token;

    @Schema(description = "认证方式，固定 Bearer")
    private String tokenType;

    @Schema(description = "有效期（秒），前端可用来做过期提醒")
    private Long expiresIn;

    @Schema(description = "登录用户信息")
    private UserVO userInfo;
}
