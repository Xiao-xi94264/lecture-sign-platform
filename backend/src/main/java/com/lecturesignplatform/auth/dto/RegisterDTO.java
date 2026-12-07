package com.lecturesignplatform.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 自助注册入参。
 *
 * <p><b>这里故意没有 roleCode 字段。</b>注册接口对学生开放，如果允许请求体指定角色，
 * 任何人改一个 JSON 字段就能注册成管理员——这是最典型的垂直提权漏洞。
 * 服务端固定写入 {@code Role.STUDENT}；主办方与管理员账号只能由管理员在后台调
 * {@code /api/users} 相关接口创建。</p>
 */
@Data
@Schema(description = "注册入参")
public class RegisterDTO {

    @Schema(description = "登录名，4-20 位字母数字下划线", example = "stu2024099")
    @NotBlank(message = "请输入用户名")
    @Pattern(regexp = "^[a-zA-Z0-9_]{4,20}$", message = "用户名须为 4-20 位字母、数字或下划线")
    private String username;

    @Schema(description = "明文密码，6-32 位", example = "Abc@123456")
    @NotBlank(message = "请输入密码")
    @Size(min = 6, max = 32, message = "密码长度须为 6-32 位")
    private String password;

    @Schema(description = "真实姓名", example = "张三")
    @NotBlank(message = "请输入真实姓名")
    @Size(max = 50, message = "姓名过长")
    private String realName;

    @Schema(description = "学号，7-20 位数字", example = "2024099")
    @NotBlank(message = "请输入学号")
    @Pattern(regexp = "^[0-9]{7,20}$", message = "学号须为 7-20 位数字")
    private String studentNo;

    @Schema(description = "学院", example = "计算机科学与技术学院")
    @Size(max = 100, message = "学院名称过长")
    private String college;

    @Schema(description = "班级", example = "软工2402")
    @Size(max = 50, message = "班级名称过长")
    private String className;

    @Schema(description = "手机号", example = "13800000000")
    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    @Schema(description = "邮箱", example = "stu2024099@lsp.local")
    @Email(message = "邮箱格式不正确")
    @Size(max = 100, message = "邮箱过长")
    private String email;
}
