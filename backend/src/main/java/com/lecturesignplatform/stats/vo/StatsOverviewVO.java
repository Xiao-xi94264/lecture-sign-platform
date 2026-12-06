package com.lecturesignplatform.stats.vo;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 总览统计卡片数据（首页/统计页顶部四张卡片）。
 *
 * <p>到场率 = 签到人数 / 有效报名人数（剔除候补、已取消）；
 * 分母为 0 时到场率与均分返回 0，不返回 null。</p>
 */
@Data
public class StatsOverviewVO {

    /** 讲座总数 */
    private Long totalLectures;

    /** 有效报名总数 */
    private Long totalRegistrations;

    /** 签到总数 */
    private Long totalCheckins;

    /** 评价总数 */
    private Long totalFeedbacks;

    /** 总到场率，百分数（如 85.5 表示 85.5%），保留两位小数 */
    private BigDecimal attendanceRate;

    /** 全站平均评分，1-5 分，保留一位小数 */
    private BigDecimal avgScore;
}
