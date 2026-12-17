package com.lecturesignplatform.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 忘记密码申请的入参（免登录接口）。
 *
 * <p><b>只收"能核对的信息"，不收新密码</b>：免登录接口一旦能设置新密码，
 * 知道学号的人就能直接接管账号。新密码由管理员端重置为初始密码。</p>
 */
@Data
@Schema(description = "忘记密码申请入参")
public class PasswordResetApplyDTO {

    @Schema(description = "学号（也是登录名）", example = "2400770080")
    @NotBlank(message = "请输入学号")
    @Pattern(regexp = "^[0-9]{7,20}$", message = "学号须为 7-20 位数字")
    private String studentNo;

    @Schema(description = "真实姓名，管理员按此核对", example = "李明")
    @NotBlank(message = "请输入姓名")
    @Size(max = 50, message = "姓名过长")
    private String realName;

    @Schema(description = "联系方式（手机/邮箱），便于管理员核实", example = "13800000000")
    @Size(max = 100, message = "联系方式过长")
    private String contact;

    @Schema(description = "申请说明", example = "密码记错了，连续登录失败")
    @Size(max = 255, message = "申请说明过长")
    private String reason;
}