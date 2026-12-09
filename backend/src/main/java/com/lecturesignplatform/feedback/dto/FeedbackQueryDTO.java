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

    /** 归一化后的页码，越界回落 1 */
    public long safePage() {
        return getPage() < 1 ? 1 : getPage();
    }

    /** 归一化后的每页条数，上限 100 */
    public long safePageSize() {
        long size = getPageSize();
        if (size < 1) {
            return 10L;
        }
        return Math.min(size, 100L);
    }
}
