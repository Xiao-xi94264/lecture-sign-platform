package com.lecturesignplatform.registration.vo;

import com.lecturesignplatform.common.enums.RegistrationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 报名单列表项。
 * <p>
 * 讲座标题 / 时间 / 地点 / 容量这些字段<b>不来自 registration 表</b>，
 * 而是 service 通过 {@code LectureQueryPort} 向 lecture 域批量取回后回填的。
 * 这样报名模块不需要 join 别人的表，符合"跨模块只走 Service"的约定。
 *
 * @author lhg
 */
@Data
@Schema(description = "报名单列表项")
public class RegistrationVO {

    @Schema(description = "报名单ID（雪花）")
    private Long id;

    @Schema(description = "讲座ID")
    private Long lectureId;

    @Schema(description = "讲座标题（lecture 域回填）")
    private String lectureTitle;

    @Schema(description = "讲座开始时间（lecture 域回填）")
    private LocalDateTime lectureStartTime;

    @Schema(description = "讲座地点（lecture 域回填）")
    private String lectureLocation;

    @Schema(description = "讲座容量（lecture 域回填；null 表示不限名额）")
    private Integer lectureCapacity;

    @Schema(description = "报名人ID")
    private Long userId;

    @Schema(description = "报名人昵称（auth 域回填，未接入时为 null）")
    private String userName;

    @Schema(description = "报名单状态枚举")
    private RegistrationStatus status;

    @Schema(description = "状态中文，前端直接展示")
    private String statusText;

    @Schema(description = "候补序号，仅 WAITLISTED 有值，1 为队首")
    private Integer queueNo;

    @Schema(description = "我前面还有几个候补，仅 WAITLISTED 有意义")
    private Integer waitlistAhead;

    @Schema(description = "报名时间")
    private LocalDateTime appliedAt;

    @Schema(description = "审核时间")
    private LocalDateTime approvedAt;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;
}