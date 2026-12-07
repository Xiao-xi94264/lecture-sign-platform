package com.lecturesignplatform.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 登录入参 */
@Data
@Schema(description = "登录入参")
public class LoginDTO {

    @Schema(description = "登录名", example = "admin")
    @NotBlank(message = "请输入用户名")
    @Size(max = 50, message = "用户名过长")
    private String username;

    @Schema(description = "明文密码，服务端与 BCrypt 密文比对", example = "Abc@123456")
    @NotBlank(message = "请输入密码")
    @Size(max = 64, message = "密码过长")
    private String password;
}
