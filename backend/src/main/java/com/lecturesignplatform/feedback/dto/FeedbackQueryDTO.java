package com.lecturesignplatform.feedback.dto;

import com.lecturesignplatform.common.result.PageQuery;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 讲座评价分页查询入参，按讲座聚合展示评价列表。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class FeedbackQueryDTO extends PageQuery {

    /** 讲座 ID */
    private Long lectureId;
}
