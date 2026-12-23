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
    PASSWORD_RESET_PENDING(10008, "已有待审核的重置申请，请等待管理员处理"),
    PASSWORD_RESET_HANDLED(10009, "该申请已处理，请勿重复操作"),
    LECTURE_NOT_FOUND(11001, "讲座不存在"),
    LECTURE_STATUS_ILLEGAL(11002, "当前讲座状态不允许该操作"),
    LECTURE_TIME_CONFLICT(11003, "讲座时间与已有安排冲突"),
    LECTURE_HAS_REGISTRATION(11004, "已有报名记录，不能删除讲座"),
    CATEGORY_NOT_FOUND(11005, "讲座分类不存在"),
    CATEGORY_IN_USE(11006, "该分类下还有讲座，不能删除"),
    CATEGORY_CODE_DUPLICATE(11007, "分类编码已存在"),

    // ==================== 20xxx 报名与名额（lhg） ====================
    // 取值以 registration.support.RegistrationErrorCodes 的实际实现为准（2026-12-07 对齐）。
    // 两处必须同值：这里改一个数，那边就要跟着改，否则文档写的码和接口返回的码会对不上。
    REGISTRATION_ILLEGAL_TRANSITION(20001, "当前报名状态不允许该操作"),
    REGISTRATION_NOT_FOUND(20002, "报名记录不存在"),
    REGISTRATION_DUPLICATE(20003, "你已经报名过该讲座"),
    REGISTRATION_LECTURE_NOT_OPEN(20004, "该讲座未开放报名或报名已截止"),
    REGISTRATION_NO_SEAT(20005, "名额已满，无法转正"),
    REGISTRATION_NOT_OWNER(20006, "仅管理员或主讲人可执行该操作"),
    WAITLIST_EMPTY(20007, "候补队列为空"),
    WAITLIST_NOT_IN(20008, "该报名单不在候补状态"),
    REGISTRATION_LECTURE_NOT_FINISHED(20009, "讲座尚未结束，不能判定未签到"),
    REGISTRATION_UNAUTHENTICATED(20010, "未登录或登录已过期"),
    // NL2SQL 智能问数（owner: lhg，2026-12-21 追加）
    AI_QUESTION_UNSUPPORTED(20011, "这个问题暂时不能转换为统计查询，可以试试下面的示例"),
    AI_SQL_REJECTED(20012, "生成的 SQL 未通过安全校验"),
    AI_QUERY_FAILED(20013, "统计查询执行失败，请缩小范围后重试"),
    AI_QUERY_TIMEOUT(20014, "查询超时，请缩短时间范围"),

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
