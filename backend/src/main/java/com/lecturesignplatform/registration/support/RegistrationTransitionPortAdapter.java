package com.lecturesignplatform.registration.support;

import com.lecturesignplatform.checkin.port.RegistrationTransitionPort;
import com.lecturesignplatform.common.enums.RegistrationStatus;
import com.lecturesignplatform.registration.service.RegistrationStateMachine;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Set;

/**
 * 报名域对 {@link RegistrationTransitionPort} 的适配实现（owner: lhg）。
 *
 * <p><b>本类不含任何业务判断</b>：合法性能否流转、并发如何条件更新、状态日志写什么，
 * 全部由 {@link RegistrationStateMachine#transit} 一处决定。适配层只做三件事：
 * 把端口方法映射到目标状态、规范化操作人类型、原样透传备注。</p>
 *
 * <p>这样做的原因：{@code registration.status} 的写入口全项目只有 {@code transit} 一个，
 * 签到/评价域若自己 update 报名表，{@code status_log} 立刻断链，B4「每次流转都有记录」直接失分。</p>
 *
 * <p>事务：{@code transit} 声明为 {@code Propagation.MANDATORY}，要求调用方已有事务。
 * 调用方 {@code CheckinRecordService} / {@code FeedbackService} 的写方法均标了
 * {@code @Transactional}，签到记录/评价与报名状态推进因此同生共死。</p>
 *
 * @author lhg
 */
@Component
@RequiredArgsConstructor
public class RegistrationTransitionPortAdapter implements RegistrationTransitionPort {

    /** 状态日志允许的操作人类型，与 {@code status_log.operator_type} 注释口径一致 */
    private static final Set<String> OPERATOR_TYPES = Set.of("USER", "ADMIN", "SYSTEM");

    private final RegistrationStateMachine stateMachine;

    @Override
    public void checkIn(Long registrationId, Long operatorId, String operatorType, String remark) {
        transit(registrationId, RegistrationStatus.CHECKED_IN, operatorId, operatorType, remark);
    }

    @Override
    public void markAttended(Long registrationId, Long operatorId, String operatorType, String remark) {
        transit(registrationId, RegistrationStatus.ATTENDED, operatorId, operatorType, remark);
    }

    @Override
    public void markEvaluated(Long registrationId, Long operatorId, String operatorType, String remark) {
        transit(registrationId, RegistrationStatus.EVALUATED, operatorId, operatorType, remark);
    }

    private void transit(Long registrationId, RegistrationStatus target,
                         Long operatorId, String operatorType, String remark) {
        stateMachine.transit(registrationId, target, operatorId, normalize(operatorType), remark);
    }

    /**
     * 操作人类型白名单：只接受 USER / ADMIN / SYSTEM。
     * 非法值回落 USER 而不是抛错——日志字段写错不该让一笔已成功的业务失败，
     * 但也不能把脏值写进 {@code status_log}。
     */
    private String normalize(String operatorType) {
        if (!StringUtils.hasText(operatorType)) {
            return "USER";
        }
        String upper = operatorType.trim().toUpperCase();
        return OPERATOR_TYPES.contains(upper) ? upper : "USER";
    }
}
