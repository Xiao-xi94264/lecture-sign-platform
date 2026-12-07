package com.lecturesignplatform.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改个人资料入参（{@code PUT /auth/me}）。
 *
 * <p><b>只允许改这几项。</b>登录名、学号、角色码、账号状态都不在这里：
 * </p>
 * <ul>
 *   <li>{@code username} / {@code studentNo} 是唯一键，改了会影响历史报名单的指向，
 *       只能由管理员在后台处理</li>
 *   <li>{@code roleCode} 能改就等于自助提权</li>
 *   <li>{@code status} 能改就等于可以自己解禁</li>
 * </ul>
 *
 * <p><b>空值语义：</b>字段为 {@code null} 表示"本次不修改"，不是"清空"。
 * 所以传 {@code {"phone": null}} 不会把手机号抹掉。要清空某个可选字段，
 * 传空字符串（如 {@code {"phone": ""}}）。这条约定在 Service 里实现。</p>
 */
@Data
@Schema(description = "修改个人资料入参（null 表示不修改）")
public class ProfileUpdateDTO {

    @Schema(description = "真实姓名")
    @Size(max = 50, message = "姓名过长")
    private String realName;

    @Schema(description = "学院")
    @Size(max = 100, message = "学院名称过长")
    private String college;

    @Schema(description = "班级")
    @Size(max = 50, message = "班级名称过长")
    private String className;

    @Schema(description = "手机号")
    @Pattern(regexp = "^$|^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;

    @Schema(description = "邮箱")
    @Email(message = "邮箱格式不正确")
    @Size(max = 100, message = "邮箱过长")
    private String email;

    @Schema(description = "头像 URL")
    @Size(max = 255, message = "头像地址过长")
    private String avatar;
}
