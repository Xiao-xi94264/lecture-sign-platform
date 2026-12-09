package com.lecturesignplatform.lecture.vo;

import com.lecturesignplatform.lecture.entity.LectureCategory;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 讲座分类出参。
 *
 * <p>多带一个 {@link #lectureCount}：分类下拉里显示"技术分享(482)"，
 * 管理端能一眼看出哪个分类是空壳、哪个已经被业务用起来。
 * 这个数字只在下拉/列表接口里算一次，讲座 VO 里不带，避免每行都做一次聚合。</p>
 */
@Data
@Schema(description = "讲座分类")
public class CategoryVO {

    @Schema(description = "分类 ID")
    private Long id;

    @Schema(description = "分类编码")
    private String code;

    @Schema(description = "分类名称")
    private String name;

    @Schema(description = "排序号，越小越靠前")
    private Integer sortNo;

    @Schema(description = "该分类下的有效讲座数（不含逻辑删除），仅在列表接口填充")
    private Long lectureCount;

    /**
     * 实体转 VO，不带讲座数。
     *
     * @param category 分类实体，可为 null
     */
    public static CategoryVO of(LectureCategory category) {
        if (category == null) {
            return null;
        }
        CategoryVO vo = new CategoryVO();
        vo.setId(category.getId());
        vo.setCode(category.getCode());
        vo.setName(category.getName());
        vo.setSortNo(category.getSortNo());
        return vo;
    }
}
