package com.lecturesignplatform.checkin.support;

import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 当前登录人解析（owner: lqk），供 checkin / feedback / stats 三个子域复用。
 *
 * <p><b>鉴权入口唯一</b>：真正的登录校验由 zjx 的 JWT 拦截器完成，它把解析出的
 * 用户 ID 与角色写进 request attribute。本类只是全组读取该结果的一处适配，
 * 不做密码校验、不签发令牌。若 zjx 最终使用的 attribute 键名不同，只需改下面
 * 两个常量，签到/评价/统计的其余代码不动。</p>
 *
 * <p><b>跨模块边界</b>：本类位于 lqk 域内，不注入 registration 等别人的包；
 * 角色口径以本地 {@link Role} 枚举（STUDENT / ORGANIZER / ADMIN）为准。</p>
 *
 * <p>前端路由守卫只负责「看不见按钮」，后端仍必须按角色再校验一次（越权用例见
 * {@code docs/api-test/}）。</p>
 */
@Component
public class CurrentUserResolver {

    /** 与 zjx JWT 拦截器约定：登录用户 ID 放在该 attribute 上 */
    private static final String ATTR_USER_ID = "userId";
    /** 与 zjx JWT 拦截器约定：角色放在该 attribute 上 */
    private static final String ATTR_ROLE = "role";

    /** 本地开发 / 接口直调时的兜底请求头，拦截器未就绪前可用于模拟登录人 */
    private static final String HEADER_USER_ID = "X-User-Id";
    private static final String HEADER_ROLE = "X-User-Role";

    /**
     * 取当前登录用户 ID；取不到按未登录处理，抛 {@link ResultCode#UNAUTHORIZED}。
     *
     * @return 登录用户 ID（非空）
     */
    public Long requireUserId() {
        Long userId = currentUserId();
        if (userId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED, "未登录或登录已失效");
        }
        return userId;
    }

    /**
     * 取当前登录用户 ID；可能为 {@code null}（用于游客可看列表这类场景）。
     */
    public Long currentUserId() {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return null;
        }
        Object attr = request.getAttribute(ATTR_USER_ID);
        if (attr == null) {
            attr = request.getHeader(HEADER_USER_ID);
        }
        return parseLong(attr);
    }

    /**
     * 取当前角色；取不到或无法识别时兜底为最小权限 {@link Role#STUDENT}。
     */
    public Role currentRole() {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return Role.STUDENT;
        }
        Object attr = request.getAttribute(ATTR_ROLE);
        if (attr == null) {
            attr = request.getHeader(HEADER_ROLE);
        }
        return parseRole(attr);
    }

    /** 是否管理员 */
    public boolean isAdmin() {
        return Role.ADMIN == currentRole();
    }

    /**
     * 是否管理端角色（管理员或主办方）。
     * 批量核销、代操作签到等需要该身份；学生自助签到不要求。
     */
    public boolean isManager() {
        Role role = currentRole();
        return Role.ADMIN == role || Role.ORGANIZER == role;
    }

    /**
     * 操作来源标记，写进签到记录的操作人语境：管理端操作记 {@code ORGANIZER}，
     * 学生自助记 {@code USER}。
     */
    public String operatorType() {
        return isManager() ? "ORGANIZER" : "USER";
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
            return Long.valueOf(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Role parseRole(Object value) {
        if (value == null) {
            return Role.STUDENT;
        }
        if (value instanceof Role role) {
            return role;
        }
        if (value instanceof Number number) {
            return safeRoleOf(number.intValue());
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return Role.STUDENT;
        }
        // 兼容传角色码（int）或枚举名（STUDENT / ORGANIZER / ADMIN）
        if (text.matches("\\d+")) {
            return safeRoleOf(Integer.parseInt(text));
        }
        try {
            return Role.valueOf(text.toUpperCase());
        } catch (IllegalArgumentException e) {
            return Role.STUDENT;
        }
    }

    private Role safeRoleOf(int code) {
        try {
            return Role.of(code);
        } catch (IllegalArgumentException e) {
            return Role.STUDENT;
        }
    }
}
