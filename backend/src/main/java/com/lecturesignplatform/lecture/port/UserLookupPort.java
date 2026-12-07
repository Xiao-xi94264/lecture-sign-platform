package com.lecturesignplatform.lecture.port;

import java.util.Collection;
import java.util.Map;

/**
 * 用户信息查询端口。<b>由 lecture 域声明，由 auth 域实现（见
 * {@code com.lecturesignplatform.auth.support.UserLookupAdapter}）。</b>
 *
 * <p><b>为什么要绕这一层，而不是 lecture 直接注入 UserMapper：</b></p>
 * <ol>
 *   <li>直接注入 {@code UserMapper} 等于 lecture 域依赖 auth 域的<b>实现细节</b>，
 *       以后 auth 把 {@code sys_user} 拆表、或加缓存、或改成远程调用，
 *       lecture 会被迫跟着改。</li>
 *   <li>接口由<b>使用方</b>声明，auth 只负责满足它。这样 lecture 的编译期依赖
 *       只是一个"我需要什么"的清单，反过来 auth 也能独立演进。</li>
 * </ol>
 *
 * <p><b>为什么是批量接口而不是 {@code findRealName(Long id)}：</b>列表页一页 10 条讲座，
 * 单条接口会变成 10 次查询（典型 N+1）。批量一次查回来，主讲方增删都不影响调用方。</p>
 *
 * <p>M2 阶段 lhg 的 {@code registration.support.LectureQueryPort} 是同一个思路的镜像：
 * 报名域声明"我要讲座的哪几个字段"，lecture 域实现。两个端口互不嵌套，
 * 避免两个域互相依赖形成编译环。</p>
 */
public interface UserLookupPort {

    /**
     * 批量取用户的真实姓名。
     *
     * @param userIds 用户 ID 集合，允许为空；空集合返回空 Map，**不要返回 null**
     * @return {@code userId -> realName}。查不到或已被逻辑删除的 ID 不出现在返回里，
     *         调用方需自行兜底（本项目统一显示"未知用户"）
     */
    Map<Long, String> findRealNames(Collection<Long> userIds);
}
