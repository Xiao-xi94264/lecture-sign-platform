package com.lecturesignplatform.registration.support;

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
 * 关于权限：前端路由守卫只负责"看不见按钮"，<b>后端必须再校验一次</b>（越权用例在 api-test 里）。
 *
 * @author lhg
 */
@Component
public class CurrentUserResolver {

    /** 与 zjx 的 JwtInterceptor 约定：登录用户ID放在这个 attribute 上 */
    private static final String ATTR_USER_ID = "userId";
    /** 与 zjx 的 JwtInterceptor 约定：角色名放在这个 attribute 上（STUDENT / TEACHER / ADMIN） */
    private static final String ATTR_ROLE = "role";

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
        Object attr = request.getAttribute(ATTR_USER_ID);
        if (attr == null) {
            attr = request.getHeader("X-User-Id");
        }
        return parseLong(attr);
    }

    /** 当前角色名，取不到返回 STUDENT（最小权限） */
    public String currentRole() {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return "STUDENT";
        }
        Object attr = request.getAttribute(ATTR_ROLE);
        if (attr == null) {
            attr = request.getHeader("X-User-Role");
        }
        return attr == null ? "STUDENT" : String.valueOf(attr).toUpperCase();
    }

    /** 是否管理员 */
    public boolean isAdmin() {
        return "ADMIN".equals(currentRole());
    }

    /** 是否是管理端角色（管理员或主讲人），报名审核 / 转正 / 未签到取消需要这个身份 */
    public boolean isManager() {
        String role = currentRole();
        return "ADMIN".equals(role) || "TEACHER".equals(role);
    }

    /** 操作来源，写进 status_log.operator_type */
    public String operatorType() {
        return isManager() ? "ADMIN" : "USER";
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
        try {
            return Long.valueOf(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}