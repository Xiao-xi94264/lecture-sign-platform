package com.lecturesignplatform.lecture.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 修改讲座入参。
 *
 * <p>字段为 {@code null} 表示"本次不修改"，不是"清空"。只有状态为草稿或已发布时
 * 才允许调用（状态判定在 Service，因为要看库里的当前状态）。</p>
 *
 * <p>注意 {@code capacity} 改小是允许的，但不会把已报名的人挤出去——名额只影响
 * 新的报名请求，是否候补由报名域在落库时判定。这条边界要在答辩时讲清，
 * 否则会被问"改小名额那已报名的人怎么办"。</p>
 */
@Data
@Schema(description = "修改讲座入参（null 表示不修改）")
public class LectureUpdateDTO {

    @Schema(description = "讲座标题")
    @Size(max = 100, message = "标题不能超过 100 字")
    private String title;

    @Schema(description = "主讲人姓名")
    @Size(max = 50, message = "主讲人姓名过长")
    private String speaker;

    @Schema(description = "主讲人头衔")
    @Size(max = 50, message = "头衔过长")
    private String speakerTitle;

    @Schema(description = "分类 ID；不传表示不修改")
    private Long categoryId;

    @Schema(description = "举办地点")
    @Size(max = 100, message = "地点过长")
    private String location;

    @Schema(description = "开始时间", example = "2026-12-15 10:00:00")
    private LocalDateTime startTime;

    @Schema(description = "结束时间", example = "2026-12-15 11:30:00")
    private LocalDateTime endTime;

    @Schema(description = "名额，0 表示不限")
    @Min(value = 0, message = "名额不能为负数，不限名额请填 0")
    private Integer capacity;

    @Schema(description = "封面图 URL")
    @Size(max = 255, message = "封面地址过长")
    private String coverUrl;

    @Schema(description = "讲座简介")
    @Size(max = 2000, message = "简介不能超过 2000 字")
    private String description;
}
