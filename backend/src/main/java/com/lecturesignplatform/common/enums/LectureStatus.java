package com.lecturesignplatform.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.Getter;

/**
 * 讲座状态。数据库 {@code lecture.status} 存 {@link #code}。
 *
 * <p>流转方向（由 zjx 在 {@code lecture} 域内实现校验）：</p>
 * <pre>
 * DRAFT ──发布──> PUBLISHED ──到达开始时间──> ONGOING ──结束──> FINISHED
 *   │                │
 *   └──删除          └──取消──> CANCELLED
 * </pre>
 *
 * <p>只有 {@code DRAFT} 和 {@code PUBLISHED} 可以编辑；{@code ONGOING} 之后
 * 只能操作报名与签到，不能再改标题、时间、容量。</p>
 */
@Getter
public enum LectureStatus {

    DRAFT(0, "草稿"),
    PUBLISHED(1, "已发布"),
    ONGOING(2, "进行中"),
    FINISHED(3, "已结束"),
    CANCELLED(4, "已取消");

    @EnumValue
    private final int code;
    private final String desc;

    LectureStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /** 是否允许报名：只有已发布状态可以报名，进行中已停止入口 */
    public boolean canRegister() {
        return this == PUBLISHED;
    }

    /** 是否允许编辑讲座基本信息 */
    public boolean canEdit() {
        return this == DRAFT || this == PUBLISHED;
    }

    public static LectureStatus of(int code) {
        for (LectureStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知讲座状态码: " + code);
    }
}
