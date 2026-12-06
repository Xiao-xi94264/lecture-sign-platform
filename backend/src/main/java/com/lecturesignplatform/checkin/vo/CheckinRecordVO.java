package com.lecturesignplatform.checkin.vo;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 签到记录列表项 VO。不返回逻辑删除、更新时间等内部字段；
 * {@code userName} 由 Service 经报名/用户服务回填，列表展示用。
 */
@Data
public class CheckinRecordVO {

    /** 签到记录 ID */
    private Long id;

    /** 报名记录 ID */
    private Long registrationId;

    /** 讲座 ID */
    private Long lectureId;

    /** 签到码（审计展示） */
    private String checkinCode;

    /** 签到时间 */
    private LocalDateTime checkinTime;

    /** 签到方式：1 自助签到 2 主讲人手动核销 3 批量核销 */
    private Integer checkinMethod;

    /** 核销操作人 ID（自助签到为空） */
    private Long operatorId;

    /** 学生昵称/姓名（回填展示用） */
    private String userName;
}
