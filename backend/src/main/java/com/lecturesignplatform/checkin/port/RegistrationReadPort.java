package com.lecturesignplatform.checkin.port;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 报名域<b>只读查询端口</b>（consumer-defined interface，owner: lqk 声明，lhg 实现适配）。
 *
 * <p>依赖倒置：签到/评价域只依赖这个"我要什么"的接口，不注入报名域 Mapper、
 * 不直连报名状态机。报名域实现后在本包接口上提供一个适配 Bean 即可接通；
 * 未接通时调用方以 {@code ObjectProvider#getIfAvailable()} 判空兜底。</p>
 *
 * @author lqk
 */
public interface RegistrationReadPort {

    /**
     * 按报名单 ID 取摘要，不存在返回 null。
     */
    RegistrationBrief findById(Long registrationId);

    /**
     * 按"讲座 + 登录用户"定位本人报名单，不存在返回 null。
     * 学生自助签到用它把"当前登录人 + 讲座"映射成报名单。
     */
    RegistrationBrief findByLectureAndUser(Long lectureId, Long userId);

    /**
     * 按用户反查其名下全部报名单 ID，供签到列表按学生过滤。
     *
     * <p>签到表只存 {@code registration_id}，没有 {@code user_id}，按人筛必须先经报名域
     * 把用户映射成报名单。默认返回空集合表示"该实现不支持按用户过滤"——调用方据此
     * 直接返回空页，而不是退化成不过滤（那会把全站签到记录交出去，属越权）。</p>
     */
    default List<Long> findIdsByUser(Long userId) {
        return List.of();
    }

    /**
     * 批量取摘要，列表页一次性回填归属，避免 N+1；空集合返回空 Map，不返回 null。
     * 默认实现退化为逐个调用，报名域有批量查询可覆盖。
     */
    default Map<Long, RegistrationBrief> mapByIds(Collection<Long> registrationIds) {
        Map<Long, RegistrationBrief> result = new HashMap<>();
        if (registrationIds == null || registrationIds.isEmpty()) {
            return result;
        }
        for (Long id : registrationIds) {
            if (id == null || result.containsKey(id)) {
                continue;
            }
            RegistrationBrief brief = findById(id);
            if (brief != null) {
                result.put(id, brief);
            }
        }
        return result;
    }
}
