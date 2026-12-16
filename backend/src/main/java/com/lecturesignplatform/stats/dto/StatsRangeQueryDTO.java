package com.lecturesignplatform.stats.dto;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

/**
 * 统计时间范围查询入参。讲座 ID 与日期范围均可选；
 * 日期区间合法性（开始不晚于结束）在 Service 层校验，非法抛 32001。
 */
@Data
public class StatsRangeQueryDTO {

    /** 讲座 ID（不传则统计全部讲座） */
    private Long lectureId;

    /** 统计起始日期（含），格式 yyyy-MM-dd */
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    /** 统计截止日期（含），格式 yyyy-MM-dd */
    @DateTimeFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;

    /**
     * 到场率柱状图最多返回多少场（按报名数倒序截断）。
     * 百万级数据下有 30 万场讲座，全量返回既没意义又会把接口拖到几十秒；默认 15，上限 50。
     */
    private Integer limit;
}
