package com.lecturesignplatform.lecture.dto;

import com.lecturesignplatform.common.result.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 讲座列表查询入参。
 *
 * <p>时间区间用 {@link LocalDate} 而不是 {@code LocalDateTime}：列表页的筛选器就是
 * 两个日期选择框，传"从哪天到哪天"最自然。Service 里会把它展开成
 * {@code [startFrom 00:00:00, startTo+1 天 00:00:00)} 的左闭右开区间，
 * 避免用户选 12-07 却查不到当天 23:59 的讲座这种经典错误。</p>
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "讲座列表查询入参")
public class LectureQuery extends PageQuery {

    @Schema(description = "关键字，模糊匹配标题 / 主讲人 / 地点")
    private String keyword;

    @Schema(description = "状态码：0草稿 1已发布 2已截止 3进行中 4已结束 5已归档，不传表示全部")
    @Min(value = 0, message = "讲座状态不合法")
    @Max(value = 5, message = "讲座状态不合法")
    private Integer status;

    @Schema(description = "开始日期（含），格式 yyyy-MM-dd")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startFrom;

    @Schema(description = "结束日期（含），格式 yyyy-MM-dd")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate startTo;

    @Schema(description = "仅看某位主办方创建的讲座，不传表示全部")
    private Long organizerId;

    @Schema(description = "分类 ID，不传表示全部分类；传 0 表示只看未分类")
    private Long categoryId;
}
