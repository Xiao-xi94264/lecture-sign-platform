package com.lecturesignplatform.checkin.dto;

import com.lecturesignplatform.common.result.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 签到记录分页查询入参。按讲座（必选场景）或用户筛选。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CheckinQueryDTO extends PageQuery {

    /** 讲座 ID（按某讲座查签到列表时传入） */
    private Long lectureId;

    /** 用户 ID（按学生查签到记录时传入，管理员/主讲人视角） */
    private Long userId;
}
