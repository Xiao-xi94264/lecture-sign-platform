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
 * <p><b>存储约定（2026-12-07 定稿，全组统一）</b>：数据库 {@code registration.status}、
 * {@code status_log.from_status}、{@code status_log.to_status} 一律用
 * <b>{@code VARCHAR(20)} 存枚举名</b>（如 {@code 'REGISTERED'}），不存数字。</p>
 *
 * <p>原因有三条，改之前先读完：</p>
 * <ol>
 *   <li>{@code status_log} 是答辩现场要展示的证据表，{@code select * from status_log} 出来
 *       直接是「候补 → 已报名」，不是「0 → 1」，不用现场翻译。</li>
 *   <li>名额统计、候补队列、超时未签到扫描这些查询都要跨模块手写 SQL
 *       （{@code AND status IN ('REGISTERED','CHECKED_IN')}），存字符串才不会出现
 *       「MyBatis-Plus 存 1、手写 SQL 查 'REGISTERED'」这种静默查不到的问题。</li>
 *   <li>{@code Role} / {@code LectureStatus} 仍然用数字码，因为前端 {@code meta.roles} 按
 *       {@code [1,2,3]} 比较。两种风格并存是刻意为之，不是遗漏。</li>
 * </ol>
 *
 * <p>正常主链路（与 {@code RegistrationStateMachine} 一致）：</p>
 * <pre>
 * WAITLISTED ──名额释放递补──> REGISTERED ──签到──> CHECKED_IN ──听完确认──> ATTENDED
 *                                                              ──评价──> EVALUATED ──归档──> ARCHIVED
 * </pre>
 * <p>异常分支：</p>
 * <pre>
 * WAITLISTED  ──取消──> CANCELLED
 * REGISTERED  ──主动取消 / 讲座开始后未签到──> CANCELLED / NO_SHOW
 * CANCELLED   ──重新报名──> REGISTERED / WAITLISTED   （复用同一行，不能新增行）
 * </pre>
 *
 * <p><b>硬规则（三人必须遵守）</b>：</p>
 * <ol>
 *   <li>任何状态变更都必须调用 {@code registration} 域里的 {@code RegistrationStateMachine}，
 *       由它校验合法性、写 {@code registration} 表、同时插一条 {@code status_log}。</li>
 *   <li>禁止在 Controller / Service 里直接 {@code update registration set status = ?}，
 *       否则状态日志会断链，「到场率」和「未签到自动取消」就对不上。</li>
 *   <li>本枚举只负责判断「能不能转」，不负责写库。唯一写入方是 lhg 的状态机。</li>
 *   <li>本文件由 zjx 独占维护。任何人要加状态，先在群里说，由 zjx 改这里并同步
 *       {@code RegistrationStateMachine}、前端状态字典、{@code database-design.md} 三处。</li>
 * </ol>
 */
@Getter
public enum RegistrationStatus {

    /** 候补：名额已满时入队，不占名额。{@code queue_no} 有值，1 为队首。 */
    WAITLISTED("候补"),

    /** 已报名：占一个名额。 */
    REGISTERED("已报名"),

    /** 已签到：核销成功，占名额。 */
    CHECKED_IN("已签到"),

    /** 已听讲：讲座结束后确认到场，占名额。 */
    ATTENDED("已听讲"),

    /** 已评价：提交反馈，占名额。英文用 EVALUATED，不要写成 REVIEWED（那是「已审核」的意思）。 */
    EVALUATED("已评价"),

    /** 已归档：流程终点，统计只读。 */
    ARCHIVED("已归档"),

    /** 已取消：用户主动取消。可重新报名，但必须复用同一行（唯一键 {@code uk_lecture_user}）。 */
    CANCELLED("已取消"),

    /** 未到场：讲座开始后仍未签到，由定时任务写入。绝对终态，不允许复活，否则到场率被污染。 */
    NO_SHOW("未到场");

    /**
     * 存库值。用 {@code @EnumValue} 固定为字符串，配合 {@code application.yml} 里的
     * {@code default-enum-type-handler: MybatisEnumTypeHandler} 生效。
     *
     * <p>构造时直接取 {@link #name()}，不再手写一遍字符串——手写就有打错的可能，
     * 一旦和枚举名不一致，前端按名字传参（{@code status: 'EVALUATED'}）会反序列化失败。</p>
     */
    @EnumValue
    private final String code;

    /** 前端展示文案，与前端状态字典保持一致。 */
    private final String desc;

    RegistrationStatus(String desc) {
        this.code = name();
        this.desc = desc;
    }

    /** 合法流转表。没有列出的组合一律视为非法，抛 {@code REGISTRATION_STATUS_ILLEGAL}。 */
    private static final Map<RegistrationStatus, Set<RegistrationStatus>> ALLOWED;

    static {
        Map<RegistrationStatus, Set<RegistrationStatus>> map = new EnumMap<>(RegistrationStatus.class);

        // 候补只会前进到「已报名」或退出
        map.put(WAITLISTED, EnumSet.of(REGISTERED, CANCELLED));

        // 已报名：正常签到 / 主动取消 / 未签到判负 / 讲座直接归档
        map.put(REGISTERED, EnumSet.of(CHECKED_IN, CANCELLED, NO_SHOW, ARCHIVED));

        // 已签到：听完确认到场，或直接归档
        map.put(CHECKED_IN, EnumSet.of(ATTENDED, ARCHIVED));

        // 已听讲：评价后进入 EVALUATED，或跳过评价直接归档
        map.put(ATTENDED, EnumSet.of(EVALUATED, ARCHIVED));

        map.put(EVALUATED, EnumSet.of(ARCHIVED));

        // 两个终态
        map.put(ARCHIVED, Collections.emptySet());
        map.put(NO_SHOW, Collections.emptySet());

        // 复活：取消后允许重新报名（与 uk_lecture_user 唯一键兼容，复用同一行改状态）
        map.put(CANCELLED, EnumSet.of(REGISTERED, WAITLISTED));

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
        return this == ARCHIVED || this == NO_SHOW;
    }

    /**
     * 是否占用名额。候补、取消、未到场都不占；归档是历史记录，也不再参与剩余名额计算。
     * 手写 SQL 统计剩余名额时必须与本方法口径一致。
     */
    public boolean isOccupyingSeat() {
        return this == REGISTERED || this == CHECKED_IN
                || this == ATTENDED || this == EVALUATED;
    }

    /** 按存库值（枚举名）反查。 */
    public static RegistrationStatus of(String code) {
        for (RegistrationStatus status : values()) {
            if (status.code.equals(code)) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知报名状态: " + code);
    }
}
