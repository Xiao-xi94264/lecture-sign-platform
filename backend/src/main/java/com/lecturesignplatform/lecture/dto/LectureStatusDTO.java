package com.lecturesignplatform.lecture.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 讲座状态流转入参。
 *
 * <p>只接受目标状态码，流转是否合法由 {@code LectureStateMachine} 判定。
 * 用 {@code PATCH /lectures/{id}/status} 而不是给"发布/截止/开始/结束"各开一个接口，
 * 是因为五个动作的入参、返回、校验骨架完全相同，拆成五个接口只会让 Controller
 * 变成五段复制粘贴，且新增状态时要同时加接口和写文档。</p>
 */
@Data
@Schema(description = "讲座状态流转入参")
public class LectureStatusDTO {

    @Schema(description = "目标状态码：1已发布 2已截止 3进行中 4已结束 5已归档", example = "1")
    @NotNull(message = "请指定目标状态")
    @Min(value = 0, message = "讲座状态不合法")
    @Max(value = 5, message = "讲座状态不合法")
    private Integer status;
}
