package com.lecturesignplatform.checkin.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 批量核销失败明细项。
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BatchCheckinFailVO {

    /** 未核销的报名单 ID */
    private Long registrationId;

    /** 失败原因（对应签到错误码提示） */
    private String reason;
}
