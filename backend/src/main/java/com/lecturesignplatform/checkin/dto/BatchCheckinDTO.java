package com.lecturesignplatform.checkin.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.util.List;

/**
 * 主讲人/管理员批量核销签到入参。
 *
 * <p>用于现场点名、批量补签：一次对某讲座下多条报名记录标记签到。
 * 逐条记录的报名归属、状态合法性在 Service 层逐条校验，非法条目
 * 计入失败明细返回，不影响其余成功条目。</p>
 */
@Data
public class BatchCheckinDTO {

    /** 讲座 ID */
    @NotNull(message = "讲座 ID 不能为空")
    private Long lectureId;

    /** 待核销的报名记录 ID 列表 */
    @NotEmpty(message = "待签到的报名记录不能为空")
    private List<Long> registrationIds;
}
