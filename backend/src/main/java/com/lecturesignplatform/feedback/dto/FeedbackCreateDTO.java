package com.lecturesignplatform.feedback.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 提交讲座评价入参。
 *
 * <p>仅已听讲（ATTENDED）的报名记录可评价；评分 1-5 由注解与数据库
 * CHECK 双重校验。{@code anonymous=1} 时列表不展示评价人。</p>
 */
@Data
public class FeedbackCreateDTO {

    /** 报名记录 ID（评价归属的报名单） */
    @NotNull(message = "报名记录 ID 不能为空")
    private Long registrationId;

    /** 评分，1-5 分 */
    @NotNull(message = "评分不能为空")
    @Min(value = 1, message = "评分最低为 1 分")
    @Max(value = 5, message = "评分最高为 5 分")
    private Integer score;

    /** 评语，可空，最长 500 字 */
    @Size(max = 500, message = "评语不能超过 500 字")
    private String content;

    /** 是否匿名：0 否 1 是，默认 0 */
    private Integer anonymous = 0;
}
