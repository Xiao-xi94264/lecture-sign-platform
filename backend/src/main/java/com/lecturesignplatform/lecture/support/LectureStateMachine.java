package com.lecturesignplatform.lecture.support;

import com.lecturesignplatform.common.enums.LectureStatus;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 讲座状态机。<b>本项目里"什么状态能变成什么状态"只在这一处定义。</b>
 *
 * <p>写成静态工具类而不是 Spring Bean：它是纯函数，没有任何依赖，
 * 单测里直接 {@code LectureStateMachine.canTransition(...)} 就能验，
 * 不用起容器。</p>
 *
 * <p><b>合法流转表：</b></p>
 * <pre>
 * DRAFT      ──> PUBLISHED                 发布（同时生成签到码）
 * PUBLISHED  ──> CLOSED                     报名截止，但讲座还没开始
 * PUBLISHED  ──> ONGOING                    直接开始（跳过"报名截止"）
 * CLOSED     ──> ONGOING                    讲座开始，签到窗口打开
 * ONGOING    ──> FINISHED                   讲座结束
 * FINISHED   ──> ARCHIVED                   归档，进入只读
 * ARCHIVED   ──> （终态，不可再变）
 * </pre>
 *
 * <p><b>为什么允许 PUBLISHED 直接到 ONGOING：</b>现实里绝大多数讲座的"报名截止"与
 * "开始"是同一时刻，若强制先点到 CLOSED 才能开始，操作者只要漏点一次，
 * 讲座就会卡在"已发布"而签到窗口永远打不开——lqk 的签到校验依赖时间与状态，
 * 这种卡死现场很难当场解释。所以把"跳过截止"作为合法捷径，
 * 但反向的 ONGOING→CLOSED 不允许：已经开始再回到"报名截止"没有任何业务含义。</p>
 *
 * <p><b>为什么没有"回退"：</b>PUBLISHED→DRAFT、FINISHED→ONGOING 这类回退一律禁止。
 * 讲座一旦公开就可能已经有人报名，状态回退会让报名单、签到记录与讲座状态互相矛盾
 * （比如状态回到草稿，报名记录却还在）。要撤销只能走"逻辑删除 + 重新建一场"。</p>
 */
public final class LectureStateMachine {

    private static final Map<LectureStatus, Set<LectureStatus>> ALLOWED;

    static {
        Map<LectureStatus, Set<LectureStatus>> map = new EnumMap<>(LectureStatus.class);
        map.put(LectureStatus.DRAFT, EnumSet.of(LectureStatus.PUBLISHED));
        map.put(LectureStatus.PUBLISHED, EnumSet.of(LectureStatus.CLOSED, LectureStatus.ONGOING));
        map.put(LectureStatus.CLOSED, EnumSet.of(LectureStatus.ONGOING));
        map.put(LectureStatus.ONGOING, EnumSet.of(LectureStatus.FINISHED));
        map.put(LectureStatus.FINISHED, EnumSet.of(LectureStatus.ARCHIVED));
        map.put(LectureStatus.ARCHIVED, EnumSet.noneOf(LectureStatus.class));
        ALLOWED = Collections.unmodifiableMap(map);
    }

    private LectureStateMachine() {
    }

    /** 某状态可以流转到的目标状态集合。终态返回空集合 */
    public static Set<LectureStatus> allowedTargets(LectureStatus from) {
        if (from == null) {
            return EnumSet.noneOf(LectureStatus.class);
        }
        return ALLOWED.getOrDefault(from, EnumSet.noneOf(LectureStatus.class));
    }

    /** 是否允许从 from 流转到 to */
    public static boolean canTransition(LectureStatus from, LectureStatus to) {
        return from != null && to != null && allowedTargets(from).contains(to);
    }

    /**
     * 断言可以流转，否则抛 11002。
     *
     * <p>错误信息里带上"当前状态 → 目标状态"和"当前允许的目标"，是因为这个接口
     * 在演示现场被误操作的概率很高，提示得含糊会出现"为什么点了没反应"的追问。</p>
     *
     * @param currentCode 库里的当前状态码
     * @param target      期望流转到的状态
     */
    public static void assertCanTransition(Integer currentCode, LectureStatus target) {
        LectureStatus current = LectureStatus.ofNullable(currentCode);
        if (current == null) {
            throw new BizException(ResultCode.LECTURE_STATUS_ILLEGAL, "讲座状态数据异常，请联系管理员");
        }
        if (target == null) {
            throw new BizException(ResultCode.PARAM_ERROR, "请指定目标状态");
        }
        if (!canTransition(current, target)) {
            throw new BizException(ResultCode.LECTURE_STATUS_ILLEGAL,
                    "不允许从「" + current.getDesc() + "」变更为「" + target.getDesc() + "」");
        }
    }
}
