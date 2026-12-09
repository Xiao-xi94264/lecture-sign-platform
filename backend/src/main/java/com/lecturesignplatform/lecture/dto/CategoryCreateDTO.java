package com.lecturesignplatform.lecture.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新建讲座分类入参。
 *
 * <p>{@code code} 限定为大写英文 + 下划线，是因为它可能被前端当作图标名、颜色 key
 * 或埋点名使用；允许中文或空格会让这些用途全部失效。校验放在 DTO 而不是只靠
 * Service，是为了让错误在参数绑定阶段就以 40001 返回，不用走到业务层。</p>
 */
@Data
@Schema(description = "新建讲座分类入参")
public class CategoryCreateDTO {

    @Schema(description = "分类编码，大写英文/数字/下划线，唯一且创建后不可修改",
            example = "ACADEMIC")
    @NotBlank(message = "请输入分类编码")
    @Size(max = 32, message = "分类编码不能超过 32 字符")
    @Pattern(regexp = "^[A-Z][A-Z0-9_]*$",
            message = "分类编码只能由大写字母、数字、下划线组成，且以字母开头")
    private String code;

    @Schema(description = "分类名称，页面展示用", example = "学术讲座")
    @NotBlank(message = "请输入分类名称")
    @Size(max = 50, message = "分类名称不能超过 50 字")
    private String name;

    @Schema(description = "排序号，越小越靠前，不传按 0 处理", example = "1")
    @Min(value = 0, message = "排序号不能为负数")
    @Max(value = 9999, message = "排序号不能超过 9999")
    private Integer sortNo;
}
