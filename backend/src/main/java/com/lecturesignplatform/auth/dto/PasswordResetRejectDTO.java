package com.lecturesignplatform.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 管理员拒绝一条密码重置申请时的入参。通过（重置）不需要入参。
 */
@Data
@Schema(description = "拒绝密码重置申请")
public class PasswordResetRejectDTO {

    @Schema(description = "拒绝原因，会显示在学生的申请记录里", example = "姓名与学号不匹配，请携带学生证到教务处")
    @Size(max = 255, message = "备注过长")
    private String remark;
}