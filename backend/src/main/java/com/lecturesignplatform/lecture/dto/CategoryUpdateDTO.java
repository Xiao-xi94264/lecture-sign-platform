package com.lecturesignplatform.lecture.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改讲座分类入参。
 *
 * <p><b>刻意不含 {@code code}</b>：编码一旦对外（前端配色映射、统计分组口径、
 * 历史截图）就不再是"内部字段"，改名会让同一分类在新旧数据里出现两个身份。
 * 真要改就新建一个分类、把讲座迁过去、再删旧的——动作可见，代价明确。</p>
 *
 * <p>字段为 null 表示不修改，与讲座修改接口同一口径。</p>
 */
@Data
@Schema(description = "修改讲座分类入参（null 表示不修改）")
public class CategoryUpdateDTO {

    @Schema(description = "分类名称", example = "学术讲座")
    @Size(max = 50, message = "分类名称不能超过 50 字")
    private String name;

    @Schema(description = "排序号，越小越靠前")
    @Min(value = 0, message = "排序号不能为负数")
    @Max(value = 9999, message = "排序号不能超过 9999")
    private Integer sortNo;
}
