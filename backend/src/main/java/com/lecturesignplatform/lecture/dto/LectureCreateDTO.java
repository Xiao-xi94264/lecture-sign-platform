package com.lecturesignplatform.lecture.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 新建讲座入参。
 *
 * <p><b>新建后一律是草稿状态</b>，不提供"直接发布"的捷径：草稿态允许反复修改
 * 时间地点，发布后会立即对学生可见并开启报名。两步分开是为了避免"建完就发，
 * 结果时间写错"——那一步要撤回只能删了重建。</p>
 *
 * <p>时间格式固定 {@code yyyy-MM-dd HH:mm:ss}（与全局 Jackson 配置一致），
 * 前端直接传 {@code "2026-12-15 10:00:00"}。</p>
 */
@Data
@Schema(description = "新建讲座入参")
public class LectureCreateDTO {

    @Schema(description = "讲座标题", example = "微服务架构与云原生实践")
    @NotBlank(message = "请输入讲座标题")
    @Size(max = 100, message = "标题不能超过 100 字")
    private String title;

    @Schema(description = "主讲人姓名", example = "李明")
    @NotBlank(message = "请输入主讲人")
    @Size(max = 50, message = "主讲人姓名过长")
    private String speaker;

    @Schema(description = "主讲人头衔", example = "教授")
    @Size(max = 50, message = "头衔过长")
    private String speakerTitle;

    @Schema(description = "分类 ID，来自 GET /categories；不传则归为未分类",
            example = "2104")
    private Long categoryId;

    @Schema(description = "举办地点", example = "计算机学院学术报告厅")
    @NotBlank(message = "请输入举办地点")
    @Size(max = 100, message = "地点过长")
    private String location;

    @Schema(description = "开始时间", example = "2026-12-15 10:00:00")
    @NotNull(message = "请选择开始时间")
    private LocalDateTime startTime;

    @Schema(description = "结束时间", example = "2026-12-15 11:30:00")
    @NotNull(message = "请选择结束时间")
    private LocalDateTime endTime;

    @Schema(description = "名额，0 表示不限", example = "60")
    @Min(value = 0, message = "名额不能为负数，不限名额请填 0")
    private Integer capacity;

    @Schema(description = "封面图 URL")
    @Size(max = 255, message = "封面地址过长")
    private String coverUrl;

    @Schema(description = "讲座简介")
    @Size(max = 2000, message = "简介不能超过 2000 字")
    private String description;
}
