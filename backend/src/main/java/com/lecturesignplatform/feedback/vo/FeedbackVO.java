package com.lecturesignplatform.feedback.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 讲座评价列表项 VO。
 *
 * <p>匿名评价（{@code anonymous=1}）由 Service 层将 {@code userName} 置空后再返回，
 * 前端据此隐藏评价人，不在前端做唯一的匿名判断。</p>
 */
@Data
public class FeedbackVO {

    /** 评价 ID */
    private Long id;

    /** 报名记录 ID */
    private Long registrationId;

    /** 讲座 ID */
    private Long lectureId;

    /** 评分，1-5 分 */
    private Integer score;

    /** 评语 */
    private String content;

    /** 是否匿名：0 否 1 是 */
    private Integer anonymous;

    /** 评价人昵称；匿名时为 null */
    private String userName;

    /** 评价时间 */
    private LocalDateTime createTime;

    /**
     * 讲座标题。仅「我的评价」列表（按角色切口径的那两套联表查询）返回；
     * 讲座详情页按 lectureId 拉列表时页面本来就知道标题，这里保持 null。
     */
    private String lectureTitle;
}
