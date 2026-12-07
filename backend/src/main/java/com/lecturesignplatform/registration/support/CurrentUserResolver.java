package com.lecturesignplatform.registration.support;

import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 取当前登录人。
 * <p>
 * 全项目只有一个鉴权入口（zjx 的 JWT 拦截器），它把解析结果放进 request attribute。
 * 本类是全组<b>唯一</b>读取该 attribute 的地方：如果 zjx 用的 key 不是 {@code userId} / {@code role}，
 * 只需要改这一个文件的常量，报名模块其它代码一行不动。
 * <p>
 * <b>角色口径以 {@code common.enums.Role} 枚举为准</b>（{@code STUDENT / ORGANIZER / ADMIN}）。
 * 早期版本按 {@code "TEACHER"} 判定主讲人，与枚举名 {@code ORGANIZER} 不一致，会让主办方
 * 在审核 / 转正接口上被当成学生拦掉 —— 而且不报错，属于"静默降权"，所以统一到枚举上。
 * <p>
 * <b>不保留请求头兜底</b>：原先 {@code X-User-Id} / {@code X-User-Role} 可以在取不到 attribute 时
 * 冒充身份，任何持有学生 token 的人只要加一个 {@code X-User-Role: ADMIN} 就能通过 {@link #isManager()}，
 * 等于把越权入口留在请求头里。本地联调请走真实登录拿 token。
 * <p>
 * 关于权限：前端路由守卫只负责"看不见按钮"，<b>后端必须再校验一次</b>（越权用例在 api-test 里）。
 *
 * @author lhg
 */
@Component
public class CurrentUserResolver {

    /** 与 zjx 的 JwtInterceptor 约定：登录用户ID放在这个 attribute 上 */
    private static final String ATTR_USER_ID = "userId";
    /** 与 zjx 的 JwtInterceptor 约定：角色名放在这个 attribute 上（STUDENT / ORGANIZER / ADMIN） */
    private static final String ATTR_ROLE = "role";
    /** 与 zjx 的 JwtInterceptor 约定：角色码放在这个 attribute 上（1 / 2 / 3） */
    private static final String ATTR_ROLE_CODE = "roleCode";

    /** 当前登录用户ID，取不到直接 401 语义的业务异常，由全局异常处理器转成 401 */
    public Long requireUserId() {
        Long userId = currentUserId();
        if (userId == null) {
            throw new BizException(RegistrationErrorCodes.UNAUTHENTICATED, "未登录或登录已过期");
        }
        return userId;
    }

    /** 当前登录用户ID，可能为 null（用于"游客也能看列表"这类场景） */
    public Long currentUserId() {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return null;
        }
        return parseLong(request.getAttribute(ATTR_USER_ID));
    }

    /** 当前角色名，取不到返回 STUDENT（最小权限） */
    public String currentRole() {
        Role role = currentRoleEnum();
        return role == null ? Role.STUDENT.name() : role.name();
    }

    /** 是否管理员 */
    public boolean isAdmin() {
        return currentRoleEnum() == Role.ADMIN;
    }

    /** 是否是管理端角色（管理员或主办方），报名审核 / 转正 / 未签到取消需要这个身份 */
    public boolean isManager() {
        Role role = currentRoleEnum();
        return role == Role.ADMIN || role == Role.ORGANIZER;
    }

    /** 操作来源，写进 status_log.operator_type */
    public String operatorType() {
        return isManager() ? "ADMIN" : "USER";
    }

    /**
     * 解析当前角色：优先用角色码（枚举查表，最不易错），退化到角色名。
     * 两者都取不到或无法识别时返回 {@code null}，由调用方按最小权限处理。
     */
    private Role currentRoleEnum() {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return null;
        }
        Role byCode = Role.ofNullable(parseInt(request.getAttribute(ATTR_ROLE_CODE)));
        if (byCode != null) {
            return byCode;
        }
        Object attr = request.getAttribute(ATTR_ROLE);
        if (attr == null) {
            return null;
        }
        try {
            return Role.valueOf(String.valueOf(attr).trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private HttpServletRequest currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            return servletAttributes.getRequest();
        }
        return null;
    }

    private Long parseLong(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Long id) {
            return id;
        }
        if (value instanceof Number number) {
            return number.longValue();
        }
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Integer parseInt(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Integer code) {
            return code;
        }
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return Integer.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
