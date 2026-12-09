package com.lecturesignplatform.checkin.port;

/**
 * 签到/评价域需要的"报名单最小视图"（consumer-defined 摘要）。
 *
 * <p>只保留签到核销与评价判定真正要用的字段，不暴露报名域 Entity 与队列内部实现；
 * 由报名域（lhg）在适配实现里从 {@code registration} 表映射出口。</p>
 *
 * @param id         报名单 ID（registration.id）
 * @param lectureId 讲座 ID
 * @param userId    报名人用户 ID（sys_user.id）
 * @param status    报名状态枚举名（WAITLISTED/REGISTERED/CHECKED_IN/ATTENDED/EVALUATED/ARCHIVED/CANCELLED/NO_SHOW）
 * @param queueNo   候补队号，非候补状态可为 null
 * @author lqk
 */
public record RegistrationBrief(
        Long id,
        Long lectureId,
        Long userId,
        String status,
        Integer queueNo) {

    /** 是否处于已报名待签到（可自助签到） */
    public boolean registered() {
        return "REGISTERED".equals(status);
    }

    /** 是否已签到（可标记听讲） */
    public boolean checkedIn() {
        return "CHECKED_IN".equals(status);
    }

    /** 是否已听讲（可提交评价） */
    public boolean attended() {
        return "ATTENDED".equals(status);
    }
}
