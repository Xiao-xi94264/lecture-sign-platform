package com.lecturesignplatform.checkin.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * 批量核销签到结果 VO。合法条目成功核销，非法条目计入失败明细，不影响其余成功条目。
 */
@Data
public class BatchCheckinVO {

    /** 成功核销条数 */
    private int successCount;

    /** 失败明细 */
    private List<BatchCheckinFailVO> failedItems = new ArrayList<>();
}
