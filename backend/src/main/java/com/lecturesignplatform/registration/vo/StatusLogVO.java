package com.lecturesignplatform.registration.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 状态流转日志项，用于报名详情页的时间线。
 *
 * @author lhg
 */
@Data
public class StatusLogVO {

    /** 变更前状态，首次报名为 null */
    private String fromStatus;

    /** 变更后状态 */
    private String toStatus;

    /** 变更后状态的中文名 */
    private String toStatusText;

    /** 操作人ID */
    private Long operatorId;

    /** 操作来源：USER / ADMIN / SYSTEM */
    private String operatorType;

    /** 流转说明 */
    private String remark;

    private LocalDateTime createTime;
}