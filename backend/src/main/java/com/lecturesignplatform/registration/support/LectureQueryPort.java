package com.lecturesignplatform.registration.support;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 报名域对 lecture 域的<b>依赖倒置端口</b>（consumer-defined interface）。
 * <p>
 * 为什么这样写：分工约定里"跨模块只允许调用对方 Service，禁止注入对方 Mapper"。
 * 如果 direct 依赖 {@code LectureService} 的具体类，一旦 zjx 调整方法名，我们整个模块就编译不过；
 * 把需求收敛成这个只有 1 个必实现方法的接口，他那边只需在 {@code LectureServiceImpl} 上
 * {@code implements LectureQueryPort}（或写一个 10 行的适配类），报名模块即可接通。
 * <p>
 * 联调前若 lecture 域还没有实现类，报名模块会自动使用
 * {@link FallbackLectureQueryPort}（见 RegistrationService），保证自己这条链路能独立自测。
 *
 * @author lhg
 */
public interface LectureQueryPort {

    /**
     * 必实现：按ID取讲座报名所需的最小信息，不存在返回 null。
     * <p>
     * 实现建议（zjx）：直接用你自己的 {@code lectureMapper.selectById(id)} 映射成 LectureBrief，
     * 不要写 join，也不要返回你自己的 Entity。
     */
    LectureBrief getBrief(Long lectureId);

    /**
     * 批量取，列表页用它一次性回填讲座标题，避免 N+1 查询。
     * 默认实现退化为逐个调用，lecture 域若有批量查询可覆盖。
     */
    default Map<Long, LectureBrief> mapByIds(Collection<Long> lectureIds) {
        Map<Long, LectureBrief> result = new HashMap<>();
        if (lectureIds == null || lectureIds.isEmpty()) {
            return result;
        }
        for (Long id : lectureIds) {
            if (id == null || result.containsKey(id)) {
                continue;
            }
            LectureBrief brief = getBrief(id);
            if (brief != null) {
                result.put(id, brief);
            }
        }
        return result;
    }

    /**
     * 可选实现：找出"已开始/已结束、需要做未签到判定"的讲座ID，供定时任务使用。
     * 默认返回空列表 —— 在 lecture 域未提供前，定时任务空转，不影响其它接口。
     */
    default List<Long> findLecturesAwaitingNoShowCheck(LocalDateTime now, int limit) {
        return List.of();
    }
}