package com.lecturesignplatform.auth.vo;

import com.lecturesignplatform.auth.entity.PasswordResetRequest;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 密码重置申请出参。学生端看自己的最新一条，管理员端看列表。
 */
@Data
@Schema(description = "密码重置申请")
public class PasswordResetVO {

    @Schema(description = "申请单 ID")
    private Long id;

    @Schema(description = "学号")
    private String studentNo;

    @Schema(description = "姓名")
    private String realName;

    @Schema(description = "联系方式")
    private String contact;

    @Schema(description = "申请说明")
    private String reason;

    @Schema(description = "状态：0 待审核 1 已重置 2 已拒绝")
    private Integer status;

    @Schema(description = "状态中文名")
    private String statusName;

    @Schema(description = "管理员备注 / 拒绝原因")
    private String remark;

    @Schema(description = "处理时间")
    private LocalDateTime handleTime;

    @Schema(description = "提交时间")
    private LocalDateTime createTime;

    public static PasswordResetVO of(PasswordResetRequest entity) {
        if (entity == null) {
            return null;
        }
        PasswordResetVO vo = new PasswordResetVO();
        vo.setId(entity.getId());
        vo.setStudentNo(entity.getStudentNo());
        vo.setRealName(entity.getRealName());
        vo.setContact(entity.getContact());
        vo.setReason(entity.getReason());
        vo.setStatus(entity.getStatus());
        vo.setStatusName(statusName(entity.getStatus()));
        vo.setRemark(entity.getRemark());
        vo.setHandleTime(entity.getHandleTime());
        vo.setCreateTime(entity.getCreateTime());
        return vo;
    }

    private static String statusName(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 0 -> "待审核";
            case 1 -> "已重置";
            case 2 -> "已拒绝";
            default -> "未知";
        };
    }
}