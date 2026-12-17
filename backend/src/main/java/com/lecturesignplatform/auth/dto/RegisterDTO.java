package com.lecturesignplatform.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 学生自助注册入参：<b>学号即登录名</b>，自己设置密码。
 *
 * <p><b>为什么去掉 username：</b>之前让学生自己想一个登录名，结果同一批人里既有
 * {@code stu2024001} 又有 {@code wangyi}，管理员在后台对不上人。改成学号做登录名后，
 * "报名单上的学号"和"登录账号"是同一个字符串，核对只需要看一处。</p>
 *
 * <p><b>依然没有 roleCode 字段：</b>注册接口对学生开放，请求体一旦能指定角色，
 * 改一个 JSON 字段就能注册成管理员——最典型的垂直提权。角色固定写死为学生；
 * 主办方与管理员账号只能由管理员在后台创建。</p>
 */
@Data
@Schema(description = "注册入参")
public class RegisterDTO {

    @Schema(description = "学号，同时作为登录名，7-20 位数字", example = "2400770080")
    @NotBlank(message = "请输入学号")
    @Pattern(regexp = "^[0-9]{7,20}$", message = "学号须为 7-20 位数字")
    private String studentNo;

    @Schema(description = "明文密码，6-32 位", example = "Abc@123456")
    @NotBlank(message = "请输入密码")
    @Size(min = 6, max = 32, message = "密码长度须为 6-32 位")
    private String password;

    @Schema(description = "真实姓名", example = "张三")
    @NotBlank(message = "请输入真实姓名")
    @Size(max = 50, message = "姓名过长")
    private String realName;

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