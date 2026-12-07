package com.lecturesignplatform.auth.dto;

import com.lecturesignplatform.common.result.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户列表查询入参。
 *
 * <p>继承 {@link PageQuery} 拿到 page / pageSize 与其上限校验，不要重复定义。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "用户列表查询入参")
public class UserQuery extends PageQuery {

    @Schema(description = "关键字，模糊匹配登录名 / 姓名 / 学号")
    private String keyword;

    @Schema(description = "角色码：1 学生 2 主办方 3 管理员，不传表示全部")
    @Min(value = 1, message = "角色码不合法")
    @Max(value = 3, message = "角色码不合法")
    private Integer roleCode;

    @Schema(description = "账号状态：1 启用 0 禁用，不传表示全部")
    @Min(value = 0, message = "账号状态不合法")
    @Max(value = 1, message = "账号状态不合法")
    private Integer status;
}
