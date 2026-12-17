package com.lecturesignplatform.auth.dto;

import com.lecturesignplatform.common.result.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 管理员端密码重置申请列表查询入参。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "密码重置申请查询入参")
public class PasswordResetQuery extends PageQuery {

    @Schema(description = "关键字，模糊匹配学号 / 姓名")
    private String keyword;

    @Schema(description = "状态：0 待审核 1 已重置 2 已拒绝，不传表示全部")
    @Min(value = 0, message = "状态不合法")
    @Max(value = 2, message = "状态不合法")
    private Integer status;
}