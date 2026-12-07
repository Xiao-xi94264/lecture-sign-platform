package com.lecturesignplatform.common.context;

import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;

/**
 * 当前请求的登录用户上下文（ThreadLocal）。<b>本文件由 zjx 独占维护。</b>
 *
 * <p>写入点是 {@code JwtInterceptor#preHandle}，清空点是它的 {@code afterCompletion}，
 * 业务代码只读不写。典型用法：</p>
 * <pre>
 * Long me = UserContext.currentUserId();          // 取当前用户 id
 * if (!UserContext.isAdmin()) { throw ... }        // 管理员才允许的操作
 * </pre>
 *
 * <p><b>三条必须遵守的约束：</b></p>
 * <ol>
 *   <li><b>必须 clear。</b>Tomcat 是线程池，线程会复用；漏了 clear，下一个请求会读到
 *       上一个用户的身份，属于越权级别的安全事故。所以 clear 放在 {@code afterCompletion}，
 *       保证即使 preHandle 之后抛异常也能被执行到。</li>
 *   <li><b>异步线程取不到。</b>{@code @Async}、{@code CompletableFuture}、定时任务都跑在
 *       别的线程上，ThreadLocal 不会传递。这些场景请把 userId 作为参数显式传进去，
 *       不要试图在子线程里调 {@link #currentUserId()}。</li>
 *   <li><b>未登录时取必须抛。</b>走 {@link #getRequired()}；只有在"白名单接口但仍想知道
 *       是谁在调"的场景才用可能为 null 的 {@link #get()}，并自行判空。</li>
 * </ol>
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    /** 写入当前登录用户，仅供拦截器调用 */
    public static void set(LoginUser user) {
        HOLDER.set(user);
    }

    /** 取当前登录用户，未登录返回 {@code null}（白名单接口场景可用） */
    public static LoginUser get() {
        return HOLDER.get();
    }

    /** 取当前登录用户，未登录抛 40003 —— 业务层需要身份时一律用这个 */
    public static LoginUser getRequired() {
        LoginUser user = HOLDER.get();
        if (user == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        return user;
    }

    /** 当前用户 id，未登录抛 40003 */
    public static Long currentUserId() {
        return getRequired().id();
    }

    /** 当前用户角色码，未登录抛 40003 */
    public static Integer currentRoleCode() {
        return getRequired().roleCode();
    }

    /** 是否管理员（角色码 3） */
    public static boolean isAdmin() {
        return Integer.valueOf(Role.ADMIN.getCode()).equals(currentRoleCode());
    }

    /**
     * 是否本人或管理员。用于"只能操作自己的记录"这类判定，
     * 避免每个 Service 都写一遍 {@code id.equals(me) || isAdmin()}。
     */
    public static boolean isSelfOrAdmin(Long ownerId) {
        return isAdmin() || getRequired().id().equals(ownerId);
    }

    /**
     * 清空上下文。<b>必须在请求结束时调用</b>，见类注释第 1 条。
     * 用 {@code remove()} 而不是 {@code set(null)}，后者会在部分容器里留下空条目。
     */
    public static void clear() {
        HOLDER.remove();
    }
}
