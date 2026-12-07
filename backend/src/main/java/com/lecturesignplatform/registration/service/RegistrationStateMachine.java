package com.lecturesignplatform.registration.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.lecturesignplatform.common.enums.RegistrationStatus;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.registration.entity.Registration;
import com.lecturesignplatform.registration.entity.StatusLog;
import com.lecturesignplatform.registration.mapper.RegistrationMapper;
import com.lecturesignplatform.registration.mapper.StatusLogMapper;
import com.lecturesignplatform.registration.support.RegistrationErrorCodes;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 报名单状态机（全组唯一的报名状态写入口）。
 * <p>
 * <b>铁律</b>：{@code registration.status} 的任何变更只能调用 {@link #transit}，
 * 因为它同时做三件事：校验流转合法性、条件更新（带旧状态做乐观并发校验）、写入 status_log。
 * 任何模块绕过它直接 {@code update registration set status = ...}，status_log 就会缺口，
 * 状态机与日志这一评分点直接掉档。
 * <p>
 * 主流程：REGISTERED → CHECKED_IN → ATTENDED → EVALUATED → ARCHIVED
 * 异常分支：名额满 → WAITLISTED →（释放名额）→ REGISTERED；未签到 → NO_SHOW；用户取消 → CANCELLED
 *
 * @author lhg
 */
@Component
@RequiredArgsConstructor
public class RegistrationStateMachine {

    /**
     * 合法流转表。不在表里的组合一律拒绝（含"自己转自己"）。
     * <p>
     * 说明两处容易引起疑问的地方：
     * <ol>
     *   <li>{@code CANCELLED → REGISTERED / WAITLISTED}：用户取消后再次报名时<b>不新插记录</b>
     *       （唯一键 uk_lecture_user 保证一人一单），而是把原单复活。它是终态的唯一例外，
     *       走同一个 transit 方法、同样写日志，所以日志链依然完整。</li>
     *   <li>{@code NO_SHOW} 保持绝对终态：错过签到的讲座不允许复活，否则统计口径被污染。</li>
     * </ol>
     */
    private static final Map<RegistrationStatus, Set<RegistrationStatus>> ALLOWED = buildAllowed();

    private final RegistrationMapper registrationMapper;
    private final StatusLogMapper statusLogMapper;

    private static Map<RegistrationStatus, Set<RegistrationStatus>> buildAllowed() {
        Map<RegistrationStatus, Set<RegistrationStatus>> map = new EnumMap<>(RegistrationStatus.class);
        map.put(RegistrationStatus.REGISTERED, EnumSet.of(
                RegistrationStatus.CHECKED_IN,
                RegistrationStatus.CANCELLED,
                RegistrationStatus.NO_SHOW,
                RegistrationStatus.ARCHIVED));
        map.put(RegistrationStatus.WAITLISTED, EnumSet.of(
                RegistrationStatus.REGISTERED,
                RegistrationStatus.CANCELLED));
        map.put(RegistrationStatus.CHECKED_IN, EnumSet.of(
                RegistrationStatus.ATTENDED,
                RegistrationStatus.ARCHIVED));
        map.put(RegistrationStatus.ATTENDED, EnumSet.of(
                RegistrationStatus.EVALUATED,
                RegistrationStatus.ARCHIVED));
        map.put(RegistrationStatus.EVALUATED, EnumSet.of(
                RegistrationStatus.ARCHIVED));
        map.put(RegistrationStatus.ARCHIVED, EnumSet.noneOf(RegistrationStatus.class));
        map.put(RegistrationStatus.NO_SHOW, EnumSet.noneOf(RegistrationStatus.class));
        // 复活：取消后允许重新报名（见类注释第 1 条）
        map.put(RegistrationStatus.CANCELLED, EnumSet.of(
                RegistrationStatus.REGISTERED,
                RegistrationStatus.WAITLISTED));
        return map;
    }

    /**
     * 执行一次状态流转：校验 → 条件更新 → 写日志。
     *
     * @param registrationId 报名单ID
     * @param target         目标状态
     * @param operatorId     操作人ID，定时任务传 null
     * @param operatorType   操作来源 USER / ADMIN / SYSTEM
     * @param remark         流转说明
     * @return 流转后的报名单
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public Registration transit(Long registrationId,
                                RegistrationStatus target,
                                Long operatorId,
                                String operatorType,
                                String remark) {
        Registration current = registrationMapper.selectById(registrationId);
        if (current == null) {
            throw new BizException(RegistrationErrorCodes.REGISTRATION_NOT_FOUND, "报名单不存在：" + registrationId);
        }
        RegistrationStatus from = current.getStatus();
        if (from == target || !canTransit(from, target)) {
            throw new BizException(RegistrationErrorCodes.ILLEGAL_TRANSITION,
                    "非法状态流转：" + textOf(from) + " → " + textOf(target));
        }

        LambdaUpdateWrapper<Registration> update = Wrappers.<Registration>lambdaUpdate()
                .eq(Registration::getId, registrationId)
                // 带旧状态做条件：并发下被别人改过就更新不到，不会写出"从错误状态出发"的流转
                .eq(Registration::getStatus, from)
                .set(Registration::getStatus, target);
        // 转正 / 取消后候补序号必须清空，否则队列里会留下"已转正但还占着队号"的脏数据
        if (target != RegistrationStatus.WAITLISTED) {
            update.set(Registration::getQueueNo, null);
        }
        if (StringUtils.hasText(remark)) {
            update.set(Registration::getRemark, remark);
        }
        int rows = registrationMapper.update(null, update);
        if (rows == 0) {
            throw new BizException(RegistrationErrorCodes.ILLEGAL_TRANSITION,
                    "报名单状态已被其他请求变更，请刷新后重试");
        }

        appendLog(registrationId, from, target, operatorId, operatorType, remark);
        return registrationMapper.selectById(registrationId);
    }

    /**
     * 首次报名时写第一条日志（from = null）。新插入的记录还没有"旧状态"，所以单独提供。
     */
    @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
    public void appendLog(Long registrationId,
                          RegistrationStatus from,
                          RegistrationStatus to,
                          Long operatorId,
                          String operatorType,
                          String remark) {
        StatusLog log = new StatusLog();
        log.setRegistrationId(registrationId);
        log.setFromStatus(from == null ? null : from.name());
        log.setToStatus(to.name());
        log.setOperatorId(operatorId);
        log.setOperatorType(StringUtils.hasText(operatorType) ? operatorType : "USER");
        log.setRemark(remark);
        statusLogMapper.insert(log);
    }

    /** 当前状态是否允许流转到目标状态 */
    public boolean canTransit(RegistrationStatus from, RegistrationStatus to) {
        if (from == null || to == null) {
            return false;
        }
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    /** 当前状态的所有后继状态，前端可不依赖它（详情接口直接下发 allowedActions） */
    public List<RegistrationStatus> nextStatuses(RegistrationStatus from) {
        return from == null ? List.of() : List.copyOf(ALLOWED.getOrDefault(from, Set.of()));
    }

    /** 状态中文名，统一口径，避免前后端各写一份字典 */
    public static String textOf(RegistrationStatus status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case REGISTERED -> "已报名";
            case WAITLISTED -> "候补中";
            case CHECKED_IN -> "已签到";
            case ATTENDED -> "已听讲";
            case EVALUATED -> "已评价";
            case ARCHIVED -> "已归档";
            case NO_SHOW -> "未签到取消";
            case CANCELLED -> "已取消";
        };
    }
}