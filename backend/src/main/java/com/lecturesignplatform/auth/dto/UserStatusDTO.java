package com.lecturesignplatform.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 账号启停入参。
 *
 * <p>用请求体而不是 {@code @RequestParam}，是为了让 PATCH 的语义完整：
 * {@code PATCH /api/users/{id}/status} + {@code {"status": 0}}。</p>
 *
 * <p>服务端会额外拦两种情况：禁用自己、禁用最后一个启用中的管理员。
 * 前者是防误操作锁死当前会话，后者是防把系统管到没人能登录。</p>
 */
@Data
@Schema(description = "账号启停入参")
public class UserStatusDTO {

    @Schema(description = "1 启用 / 0 禁用", example = "0")
    @NotNull(message = "请选择账号状态")
    @Min(value = 0, message = "账号状态只能是 0 或 1")
    @Max(value = 1, message = "账号状态只能是 0 或 1")
    private Integer status;
}
