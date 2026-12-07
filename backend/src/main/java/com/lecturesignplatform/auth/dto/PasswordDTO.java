package com.lecturesignplatform.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改密码入参。
 *
 * <p>必须带原密码：这是防"拿到别人电脑上的登录态就能直接改密码锁号"的最低要求。
 * 新密码"不能与原密码相同"的校验放在 Service，因为需要查库比对，
 * 不适合用注解表达。</p>
 */
@Data
@Schema(description = "修改密码入参")
public class PasswordDTO {

    @Schema(description = "原密码")
    @NotBlank(message = "请输入原密码")
    private String oldPassword;

    @Schema(description = "新密码，6-32 位")
    @NotBlank(message = "请输入新密码")
    @Size(min = 6, max = 32, message = "新密码长度须为 6-32 位")
    private String newPassword;
}
