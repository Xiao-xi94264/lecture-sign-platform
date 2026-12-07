package com.lecturesignplatform.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.Getter;

/**
 * 讲座状态。数据库 {@code lecture.status} 存 {@link #code}。
 *
 * <p><b>6 态按流转顺序编号，code 值即对外契约，已发布版本中不得调整顺序或复用编号。</b></p>
 * <pre>
 * DRAFT(0) ──发布──> PUBLISHED(1) ──停止报名──> CLOSED(2)
 *        ──到达开始时间──> ONGOING(3) ──结束──> FINISHED(4) ──归档──> ARCHIVED(5)
 * </pre>
 *
 * <p>说明：</p>
 * <ul>
 *   <li>原 {@code CANCELLED(4)} 已删除。取消讲座的语义由「逻辑删除 + 归档」承担，
 *       避免同一场讲座既「取消」又「归档」导致统计口径分裂。</li>
 *   <li>{@code CLOSED} 表示报名已截止但讲座尚未开始；{@code ONGOING} 表示讲座进行中，
 *       签到窗口在此期间开放。</li>
 *   <li>只有 {@code DRAFT} 和 {@code PUBLISHED} 可以编辑基本信息；
 *       {@code CLOSED} 之后只能操作报名、签到、评价。</li>
 * </ul>
 *
 * <p><b>跨域约定：</b>{@code lecture.status} 落库存 int，但报名域（lhg）的
 * {@code LectureBrief.status} 是 String 且用 {@code "PUBLISHED".equals(status)} 判定。
 * 适配层必须走 {@link #ofNullable(Integer)} 再取 {@link #name()}，不能直接把 code 传出去，
 * 否则报名会被静默判定为「未开放」且不报错。</p>
 */
@Getter
public enum LectureStatus {

    DRAFT(0, "草稿"),
    PUBLISHED(1, "已发布"),
    CLOSED(2, "已截止"),
    ONGOING(3, "进行中"),
    FINISHED(4, "已结束"),
    ARCHIVED(5, "已归档");

    @EnumValue
    private final int code;
    private final String desc;

    LectureStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /**
     * 是否允许报名：只有已发布状态可以报名。
     *
     * <p>调用方仍需叠加时间判定（{@code start_time > now()}），两条件同时满足才算报名开放；
     * 本方法只表达状态维度，不替代时间判断。</p>
     */
    public boolean canRegister() {
        return this == PUBLISHED;
    }

    /** 是否允许编辑讲座基本信息（标题、时间、地点、容量） */
    public boolean canEdit() {
        return this == DRAFT || this == PUBLISHED;
    }

    /** 是否已进入终态（不再接受任何写操作） */
    public boolean isTerminal() {
        return this == FINISHED || this == ARCHIVED;
    }

    /**
     * 严格解析：未知 code 直接抛异常。
     *
     * <p>仅用于「数据来源可信」的场景，如数据库读出之后的断言、单元测试。
     * 对来自请求参数、跨域适配、历史脏数据的 code，请改用 {@link #ofNullable(Integer)}。</p>
     *
     * @throws IllegalArgumentException code 不属于任何已定义状态
     */
    public static LectureStatus of(int code) {
        for (LectureStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知讲座状态码: " + code);
    }

    /**
     * 宽松解析：入参为 {@code null} 或未知 code 时返回 {@code null}，不抛异常。
     *
     * <p>设计意图是让调用方显式处理「状态缺失/不合法」这一分支，而不是让异常穿透到接口层。
     * 跨域适配层推荐写法（保守语义：判不出状态即视为未开放报名）：</p>
     * <pre>{@code
     * LectureStatus status = LectureStatus.ofNullable(lecture.getStatus());
     * String statusName = status == null ? null : status.name();
     * }</pre>
     *
     * @param code 数据库读出的状态码，允许为 {@code null}
     * @return 匹配的状态枚举；无匹配返回 {@code null}
     */
    public static LectureStatus ofNullable(Integer code) {
        if (code == null) {
            return null;
        }
        for (LectureStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        return null;
    }
}
