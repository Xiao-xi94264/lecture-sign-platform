package com.lecturesignplatform.checkin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 学生自助签到入参。
 *
 * <p>学生在讲座页面出示/录入签到码提交；后端结合当前登录用户与
 * {@code lectureId} 查找有效报名记录完成核销。报名状态、签到时间窗、
 * 重复签到等校验在 Service 层做，本类只负责参数绑定与基础校验。</p>
 */
@Data
public class CheckinCreateDTO {

    /** 讲座 ID */
    @NotNull(message = "讲座 ID 不能为空")
    private Long lectureId;

    /** 签到码（主讲人当场生成并下发） */
    @NotBlank(message = "签到码不能为空")
    private String checkinCode;
}
