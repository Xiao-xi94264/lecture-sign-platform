package com.lecturesignplatform.common.enums;

import com.baomidou.mybatisplus.annotation.EnumValue;
import lombok.Getter;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 报名单状态。<b>这是全项目最核心的状态机</b>，也是 JavaWeb 评分项 B4（流程事务，10 分）的落点。
 *
 * <p>正常主链路：</p>
 * <pre>
 * WAITLIST ──名额释放递补──> REGISTERED ──签到──> CHECKED_IN ──听完确认──> ATTENDED
 *                                                                  ──评价──> EVALUATED ──归档──> ARCHIVED
 * </pre>
 * <p>异常分支：</p>
 * <pre>
 * WAITLIST    ──取消/超时──> CANCELLED
 * REGISTERED  ──主动取消 / 讲座开始后未签到自动取消──> CANCELLED
 * </pre>
 *
 * <p><b>硬规则（三人必须遵守）</b>：</p>
 * <ol>
 *   <li>任何状态变更都必须调用 {@code registration} 域里的 {@code RegistrationStateMachine}，
 *       由它校验合法性、写 {@code registration} 表、同时插一条 {@code status_log}。</li>
 *   <li>禁止在 Controller / Service 里直接 {@code update registration set status = ?}，
 *       否则状态日志会断链，"到场率"和"未签到自动取消"就对不上。</li>
 *   <li>本枚举只负责判断"能不能转"，不负责写库。唯一写入方是 lhg 的状态机。</li>
 * </ol>
 */
@Getter
public enum RegistrationStatus {

    WAITLIST(0, "候补"),
    REGISTERED(1, "已报名"),
    CHECKED_IN(2, "已签到"),
    ATTENDED(3, "已听讲"),
    EVALUATED(4, "已评价"),
    ARCHIVED(5, "已归档"),
    CANCELLED(6, "已取消");

    @EnumValue
    private final int code;
    private final String desc;

    RegistrationStatus(int code, String desc) {
        this.code = code;
        this.desc = desc;
    }

    /** 合法流转表。没有列出的组合一律视为非法，抛 {@code REGISTRATION_STATUS_ILLEGAL}。 */
    private static final Map<RegistrationStatus, Set<RegistrationStatus>> ALLOWED;

    static {
        Map<RegistrationStatus, Set<RegistrationStatus>> map = new EnumMap<>(RegistrationStatus.class);
        map.put(WAITLIST, EnumSet.of(REGISTERED, CANCELLED));
        map.put(REGISTERED, EnumSet.of(CHECKED_IN, CANCELLED));
        map.put(CHECKED_IN, EnumSet.of(ATTENDED, CANCELLED));
        map.put(ATTENDED, EnumSet.of(EVALUATED));
        map.put(EVALUATED, EnumSet.of(ARCHIVED));
        map.put(ARCHIVED, Collections.emptySet());
        map.put(CANCELLED, Collections.emptySet());
        ALLOWED = Collections.unmodifiableMap(map);
    }

    /** 当前状态能否流转到目标状态。相同状态视为非法（幂等由调用方单独处理）。 */
    public boolean canTransitionTo(RegistrationStatus target) {
        if (target == null) {
            return false;
        }
        return ALLOWED.getOrDefault(this, Collections.emptySet()).contains(target);
    }

    public Set<RegistrationStatus> nextStatuses() {
        return ALLOWED.getOrDefault(this, Collections.emptySet());
    }

    /** 终态：不可再流转 */
    public boolean isTerminal() {
        return this == ARCHIVED || this == CANCELLED;
    }

    /** 是否已占用名额（候补和已取消不占） */
    public boolean isOccupyingSeat() {
        return this == REGISTERED || this == CHECKED_IN || this == ATTENDED
                || this == EVALUATED || this == ARCHIVED;
    }

    public static RegistrationStatus of(int code) {
        for (RegistrationStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知报名状态码: " + code);
    }
}
