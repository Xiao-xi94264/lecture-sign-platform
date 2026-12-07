package com.lecturesignplatform.common.result;

import lombok.Getter;

/**
 * 统一错误码。
 *
 * <p><b>分段规则（三人各占一段，永不相撞，禁止跨段添加）</b></p>
 * <ul>
 *   <li>{@code 0}          成功</li>
 *   <li>{@code 400xx}      通用（框架级，owner: zjx）</li>
 *   <li>{@code 10xxx}      账号与权限、讲座发布（owner: zjx）</li>
 *   <li>{@code 20xxx}      报名与名额、状态流转（owner: lhg）</li>
 *   <li>{@code 30xxx}      签到核销（owner: lqk）</li>
 *   <li>{@code 31xxx}      评价（owner: lqk）</li>
 *   <li>{@code 32xxx}      统计（owner: lqk）</li>
 * </ul>
 *
 * <p><b>冲突规避</b>：只在属于自己那一段的末尾追加新行，不要改动别人的行，
 * 也不要重排顺序。Git 的行级合并只在相邻行冲突，分段追加基本不会撞。</p>
 */
@Getter
public enum ResultCode {

    SUCCESS(0, "成功"),

    // ==================== 400xx 通用（zjx） ====================
    PARAM_ERROR(40001, "参数校验失败"),
    SYSTEM_ERROR(40002, "系统繁忙，请稍后重试"),
    UNAUTHORIZED(40003, "未登录或登录已失效"),
    FORBIDDEN(40004, "没有操作权限"),
    NOT_FOUND(40005, "请求的资源不存在"),
    METHOD_NOT_ALLOWED(40006, "请求方法不支持"),

    // ==================== 10xxx 账号权限 / 讲座（zjx） ====================
    LOGIN_FAILED(10001, "用户名或密码错误"),
    ACCOUNT_DISABLED(10002, "账号已被禁用"),
    TOKEN_INVALID(10003, "登录凭证无效，请重新登录"),
    OLD_PASSWORD_ERROR(10004, "原密码不正确"),
    USER_NOT_FOUND(10005, "用户不存在"),
    USERNAME_DUPLICATE(10006, "用户名已存在"),
    STUDENT_NO_DUPLICATE(10007, "该学号已被注册"),
    LECTURE_NOT_FOUND(11001, "讲座不存在"),
    LECTURE_STATUS_ILLEGAL(11002, "当前讲座状态不允许该操作"),
    LECTURE_TIME_CONFLICT(11003, "讲座时间与已有安排冲突"),
    LECTURE_HAS_REGISTRATION(11004, "已有报名记录，不能删除讲座"),

    // ==================== 20xxx 报名与名额（lhg） ====================
    REGISTRATION_DUPLICATE(20001, "你已经报名过该讲座"),
    REGISTRATION_FULL(20002, "名额已满，已加入候补队列"),
    REGISTRATION_NOT_FOUND(20003, "报名记录不存在"),
    REGISTRATION_STATUS_ILLEGAL(20004, "当前报名状态不允许该操作"),
    REGISTRATION_CANCEL_TOO_LATE(20005, "讲座开始前 2 小时内不能取消报名"),
    REGISTRATION_NOT_OWNER(20006, "不能操作他人的报名记录"),
    WAITLIST_NOT_FOUND(20007, "候补记录不存在"),

    // ==================== 30xxx 签到核销（lqk） ====================
    CHECKIN_CODE_INVALID(30001, "签到码无效"),
    CHECKIN_DUPLICATE(30002, "该讲座你已经签到过了"),
    CHECKIN_NOT_IN_WINDOW(30003, "不在签到时间范围内"),
    CHECKIN_NOT_REGISTERED(30004, "你还没有报名该讲座"),

    // ==================== 31xxx 评价（lqk） ====================
    FEEDBACK_DUPLICATE(31001, "你已经评价过该讲座"),
    FEEDBACK_NOT_ALLOWED(31002, "听完讲座后才能评价"),
    FEEDBACK_SCORE_ILLEGAL(31003, "评分必须在 1-5 之间"),

    // ==================== 32xxx 统计（lqk） ====================
    STATS_RANGE_ILLEGAL(32001, "统计时间范围不合法");

    private final int code;
    private final String message;

    ResultCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
