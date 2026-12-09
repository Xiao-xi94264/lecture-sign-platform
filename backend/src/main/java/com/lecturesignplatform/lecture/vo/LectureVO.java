package com.lecturesignplatform.lecture.vo;

import com.lecturesignplatform.common.enums.LectureStatus;
import com.lecturesignplatform.lecture.entity.Lecture;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 讲座出参。
 *
 * <p><b>两个字段是按"谁在看"动态决定的，不要在别处另写一套：</b></p>
 * <ol>
 *   <li>{@link #signCode}：只有主办方本人和管理员能看到。学生看到签到码就等于
 *       拿到了一张可以转发的"远程签到券"——签到域只校验码和时间窗口，
 *       不校验人是否在现场。这条规则必须由服务端执行，前端隐藏按钮没有意义。</li>
 *   <li>{@link #canEdit}：草稿/已发布 且 是本人或管理员。前端据此决定是否显示
 *       "编辑"按钮，避免每次点击都要先发请求才知道没权限。</li>
 * </ol>
 *
 * <p>{@link #registrationOpen} 与报名域 {@code LectureBrief.registrationOpen()}
 * 必须同口径：{@code status == PUBLISHED && now < startTime}。若这里改成只看状态，
 * 前端会显示"可报名"而后端拒绝，出现"点了没反应"的体验。</p>
 */
@Data
@Schema(description = "讲座信息")
public class LectureVO {

    @Schema(description = "讲座 ID")
    private Long id;

    @Schema(description = "标题")
    private String title;

    @Schema(description = "主讲人")
    private String speaker;

    @Schema(description = "主讲人头衔")
    private String speakerTitle;

    @Schema(description = "主办方用户 ID")
    private Long organizerId;

    @Schema(description = "主办方姓名，由用户查询端口补齐，查不到时显示「未知用户」")
    private String organizerName;

    @Schema(description = "分类 ID，未分类为 null")
    private Long categoryId;

    @Schema(description = "分类名称，由分类字典补齐，未分类时显示「未分类」")
    private String categoryName;

    @Schema(description = "地点")
    private String location;

    @Schema(description = "开始时间")
    private LocalDateTime startTime;

    @Schema(description = "结束时间")
    private LocalDateTime endTime;

    @Schema(description = "名额，0 表示不限")
    private Integer capacity;

    @Schema(description = "状态码：0草稿 1已发布 2已截止 3进行中 4已结束 5已归档")
    private Integer status;

    @Schema(description = "状态名，由状态码翻译，前端直接展示")
    private String statusName;

    @Schema(description = "签到码。仅主办方本人与管理员可见，其他角色为 null")
    private String signCode;

    @Schema(description = "封面图 URL")
    private String coverUrl;

    @Schema(description = "讲座简介")
    private String description;

    @Schema(description = "当前是否开放报名（已发布且未到开始时间）")
    private Boolean registrationOpen;

    @Schema(description = "当前用户能否编辑该讲座（草稿/已发布且为本人或管理员）")
    private Boolean canEdit;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 实体转 VO。
     *
     * @param lecture       讲座实体
     * @param organizerName 主办方姓名，可为 null（查不到时由本方法填「未知用户」）
     * @param categoryName  分类名称，可为 null（未选分类时由本方法填「未分类」）
     * @param ownerOrAdmin  查看者是否为管理员或主办方本人。签到码可见性与编辑权限
     *                      用的是同一个判定条件，所以合并成一个参数，避免调用方
     *                      分别计算两遍后其中一处写错
     */
    public static LectureVO of(Lecture lecture, String organizerName,
                               String categoryName, boolean ownerOrAdmin) {
        if (lecture == null) {
            return null;
        }
        LectureVO vo = new LectureVO();
        vo.setId(lecture.getId());
        vo.setTitle(lecture.getTitle());
        vo.setSpeaker(lecture.getSpeaker());
        vo.setSpeakerTitle(lecture.getSpeakerTitle());
        vo.setOrganizerId(lecture.getOrganizerId());
        vo.setOrganizerName(organizerName == null ? "未知用户" : organizerName);
        vo.setCategoryId(lecture.getCategoryId());
        // 分类是字典表，页面只需要名字；ID 仍保留，供"按分类筛选"回填当前选中项
        vo.setCategoryName(categoryName == null ? "未分类" : categoryName);
        vo.setLocation(lecture.getLocation());
        vo.setStartTime(lecture.getStartTime());
        vo.setEndTime(lecture.getEndTime());
        vo.setCapacity(lecture.getCapacity());

        LectureStatus status = LectureStatus.ofNullable(lecture.getStatus());
        vo.setStatus(lecture.getStatus());
        vo.setStatusName(status == null ? "未知状态" : status.getDesc());

        vo.setSignCode(ownerOrAdmin ? lecture.getSignCode() : null);
        vo.setCoverUrl(lecture.getCoverUrl());
        vo.setDescription(lecture.getDescription());
        vo.setCreateTime(lecture.getCreateTime());

        boolean publishedAndNotStarted = status == LectureStatus.PUBLISHED
                && lecture.getStartTime() != null
                && LocalDateTime.now().isBefore(lecture.getStartTime());
        vo.setRegistrationOpen(publishedAndNotStarted);

        vo.setCanEdit(ownerOrAdmin && status != null && status.canEdit());
        return vo;
    }
}
