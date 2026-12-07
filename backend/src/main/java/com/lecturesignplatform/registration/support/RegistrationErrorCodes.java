package com.lecturesignplatform.registration.support;

/**
 * 报名域错误码（20xxx 段，lhg 独占；其余段位见 docs/api-contract.md）。
 * <p>
 * 不使用魔法数字，答辩被问"为什么 20005 是名额满"时可以直接指着这个类讲分段规则。
 *
 * @author lhg
 */
public final class RegistrationErrorCodes {

    /** 非法状态流转：状态机拒绝，或目标态等于当前态 */
    public static final int ILLEGAL_TRANSITION = 20001;

    /** 报名单不存在 */
    public static final int REGISTRATION_NOT_FOUND = 20002;

    /** 重复报名：已报名 / 已在候补 / 已错过签到 */
    public static final int DUPLICATE_REGISTRATION = 20003;

    /** 讲座不存在，或当前状态不接受报名（未发布 / 已截止 / 已开始） */
    public static final int LECTURE_NOT_OPEN = 20004;

    /** 名额已满，无法转正 */
    public static final int NO_SEAT_LEFT = 20005;

    /** 无权操作该报名单（不是本人，也不是管理员/主讲人） */
    public static final int NOT_OWNER = 20006;

    /** 候补队列为空，没有可转正的对象 */
    public static final int WAITLIST_EMPTY = 20007;

    /** 报名单不在候补状态 */
    public static final int NOT_IN_WAITLIST = 20008;

    /** 讲座尚未结束，不能做未签到判定 */
    public static final int LECTURE_NOT_FINISHED = 20009;

    /** 取不到当前登录人 */
    public static final int UNAUTHENTICATED = 20010;

    private RegistrationErrorCodes() {
    }
}