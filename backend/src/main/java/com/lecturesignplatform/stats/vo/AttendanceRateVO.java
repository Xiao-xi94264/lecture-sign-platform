package com.lecturesignplatform.stats.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 到场率聚合项（按讲座维度），供统计页到场率柱状图/排行使用。
 */
@Data
public class AttendanceRateVO {

    /** 讲座 ID */
    private Long lectureId;

    /** 讲座标题（回填展示用） */
    private String lectureTitle;

    /** 有效报名人数 */
    private Long registrationCount;

    /** 签到人数 */
    private Long checkinCount;

    /** 到场率，百分数，保留两位小数；分母为 0 时为 0 */
    private BigDecimal attendanceRate;
}
