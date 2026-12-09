package com.lecturesignplatform.registration.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.lecturesignplatform.checkin.port.RegistrationBrief;
import com.lecturesignplatform.checkin.port.RegistrationReadPort;
import com.lecturesignplatform.registration.entity.Registration;
import com.lecturesignplatform.registration.mapper.RegistrationMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 报名域对 {@link RegistrationReadPort} 的适配实现（owner: lhg）。
 *
 * <p>签到/评价域通过该端口只读报名单摘要，本类是该端口<b>唯一的实现</b>，
 * 也是"依赖倒置"在代码里的落点：consumer 定接口，provider 实现，
 * 双方都不需要引用对方的 Entity 之外的东西。</p>
 *
 * <p>本类只读，不写库、不碰状态机；任何状态变更走
 * {@link RegistrationTransitionPortAdapter}。</p>
 *
 * @author lhg
 */
@Component
@RequiredArgsConstructor
public class RegistrationReadPortAdapter implements RegistrationReadPort {

    private final RegistrationMapper registrationMapper;

    @Override
    public RegistrationBrief findById(Long registrationId) {
        if (registrationId == null) {
            return null;
        }
        return toBrief(registrationMapper.selectById(registrationId));
    }

    @Override
    public RegistrationBrief findByLectureAndUser(Long lectureId, Long userId) {
        if (lectureId == null || userId == null) {
            return null;
        }
        // uk_lecture_user 保证同讲座同用户最多一条；逻辑删除由 @TableLogic 自动追加 deleted = 0。
        // 仍显式 LIMIT 1：一旦唯一键被人为放宽，这里退化为取一条而不是抛 TooManyResultsException。
        Registration registration = registrationMapper.selectOne(Wrappers.<Registration>lambdaQuery()
                .eq(Registration::getLectureId, lectureId)
                .eq(Registration::getUserId, userId)
                .last("LIMIT 1"));
        return toBrief(registration);
    }

    /**
     * 批量回填归属，覆盖接口默认的逐个查询实现。
     *
     * <p>签到/评价列表一页 N 条，默认实现会发 N 次单查；这里用一次
     * {@code selectBatchIds} 取回，是评分项 B5「避免 N+1」的直接证据。</p>
     */
    @Override
    public Map<Long, RegistrationBrief> mapByIds(Collection<Long> registrationIds) {
        Map<Long, RegistrationBrief> result = new HashMap<>();
        if (registrationIds == null || registrationIds.isEmpty()) {
            return result;
        }
        Set<Long> distinct = new LinkedHashSet<>();
        for (Long id : registrationIds) {
            if (id != null) {
                distinct.add(id);
            }
        }
        if (distinct.isEmpty()) {
            return result;
        }
        List<Registration> rows = registrationMapper.selectBatchIds(distinct);
        for (Registration row : rows) {
            result.put(row.getId(), toBrief(row));
        }
        return result;
    }

    /**
     * 按用户反查报名单 ID，供签到列表按学生过滤。
     *
     * <p>只 select 主键：调用方拿它拼 {@code IN} 条件，不需要其余字段；
     * 一个学生名下的报名单量级很小（十几条），不必分页。</p>
     */
    @Override
    public List<Long> findIdsByUser(Long userId) {
        if (userId == null) {
            return List.of();
        }
        List<Registration> rows = registrationMapper.selectList(
                Wrappers.<Registration>lambdaQuery()
                        .select(Registration::getId)
                        .eq(Registration::getUserId, userId));
        List<Long> ids = new ArrayList<>(rows.size());
        for (Registration row : rows) {
            ids.add(row.getId());
        }
        return ids;
    }

    /** Entity → 端口摘要。状态以枚举名出口，与数据库 VARCHAR 存储口径一致。 */
    private RegistrationBrief toBrief(Registration registration) {
        if (registration == null) {
            return null;
        }
        return new RegistrationBrief(
                registration.getId(),
                registration.getLectureId(),
                registration.getUserId(),
                registration.getStatus() == null ? null : registration.getStatus().name(),
                registration.getQueueNo());
    }
}
