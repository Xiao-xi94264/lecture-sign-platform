package com.lecturesignplatform.registration.support;

import java.util.Collection;
import java.util.Map;

/**
 * 报名域对 auth 域的<b>依赖倒置端口</b>：按用户 ID 批量取姓名。
 *
 * <p>和 {@link LectureQueryPort} 同一个套路——接口由使用方（报名域）声明，由提供方（auth 域）实现，
 * 所以 {@code registration} 不 import auth 的任何类，两个域编译期不互相依赖。
 * 之前列表里 {@code userName} 一直是 null（前端只好显示「用户 #2050879」），
 * 组织者看名单时根本认不出谁是谁，所以补了这个端口。</p>
 *
 * <p>批量入参而不是单个查询：一页最多 100 条，一次 {@code IN} 查完，避免 N+1。</p>
 *
 * @author lhg
 */
public interface UserNamePort {

    /**
     * 按用户 ID 批量取真实姓名；查不到的用户不会出现在返回 Map 里（不是返回 null 值）。
     *
     * @param userIds 用户 ID 集合，允许为空
     * @return userId → realName 的映射，无结果时返回空 Map
     */
    Map<Long, String> findRealNames(Collection<Long> userIds);
}