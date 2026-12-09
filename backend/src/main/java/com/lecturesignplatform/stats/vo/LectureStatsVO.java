package com.lecturesignplatform.stats.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 单场讲座统计：报名数、签到数、到场率、评价数、平均分。
 */
@Data
public class LectureStatsVO {

    /** 讲座 ID */
    private Long lectureId;

    /** 讲座标题（回填展示用） */
    private String lectureTitle;

    /** 有效报名人数 */
    private Long registrationCount;

    /** 签到人数 */
    private Long checkinCount;

    /** 到场率，百分数（签到/有效报名），保留两位小数；分母为 0 时为 0 */
    private BigDecimal attendanceRate;

    /** 评价条数 */
    private Long feedbackCount;

    /** 平均评分，1-5 分，保留一位；无评价时为 0 */
    private BigDecimal avgScore;
}
