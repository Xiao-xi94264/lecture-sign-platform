package com.lecturesignplatform.checkin.port;

/**
 * 报名域<b>状态推进入口</b>（consumer-defined interface，owner: lqk 声明，lhg 实现适配）。
 *
 * <p>每个方法内部必须走报名域状态机：校验流转合法性、带旧状态做条件更新、写状态日志；
 * 非法流转由报名域抛 {@code 20001}，报名单不存在抛 {@code 20002}。</p>
 *
 * <p>事务边界：本端口方法应加入调用方外层业务事务（传播 {@code MANDATORY} 思路），
 * 签到记录/评价写入与状态推进同生共死，任一环节失败整体回滚。</p>
 *
 * @author lqk
 */
public interface RegistrationTransitionPort {

    /**
     * 签到核销：REGISTERED → CHECKED_IN。
     *
     * @param registrationId 报名单 ID
     * @param operatorId     操作人 ID（自助签到为学生本人，批量核销为操作人）
     * @param operatorType   操作人类型：USER / ADMIN / SYSTEM
     * @param remark         备注，可空
     */
    void checkIn(Long registrationId, Long operatorId, String operatorType, String remark);

    /**
     * 标记已听讲：CHECKED_IN → ATTENDED。
     */
    void markAttended(Long registrationId, Long operatorId, String operatorType, String remark);

    /**
     * 标记已评价：ATTENDED → EVALUATED。
     */
    void markEvaluated(Long registrationId, Long operatorId, String operatorType, String remark);
}
