package com.lecturesignplatform.registration.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 报名审核 / 转正 / 取消 的入参。
 *
 * @author lhg
 */
@Data
@Schema(description = "报名单操作入参")
public class RegistrationAuditDTO {

    @Schema(description = "备注，会写进 status_log 的 remark，便于答辩时讲清每一步动机")
    private String remark;
}