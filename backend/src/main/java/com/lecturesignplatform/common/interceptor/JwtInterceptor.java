package com.lecturesignplatform.common.interceptor;

import com.lecturesignplatform.common.context.LoginUser;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import com.lecturesignplatform.common.util.JwtUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 登录态拦截器。<b>本文件由 zjx 独占维护，注册点在 {@code WebMvcConfig}。</b>
 *
 * <p>职责只有三件事：取 token → 校验 → 写上下文。业务规则（谁能改哪条数据）
 * 不在这里做，一律放到 Service 层用 {@code UserContext} 判定，否则拦截器会膨胀成
 * 一个谁也看不懂的"权限 if-else 大泥球"。</p>
 *
 * <p><b>错误码的选择：</b>缺 token 抛 {@code 40003}（未登录），token 存在但无效/过期抛
 * {@code 10003}（凭证无效）。前端 {@code request.js} 的 {@code UNAUTHORIZED_CODES}
 * 同时包含这两个码，都会被踢回登录页 —— 改动其中任何一侧都要同时改另一侧。</p>
 */
@Component
@RequiredArgsConstructor
public class JwtInterceptor implements HandlerInterceptor {

    /**
     * 跨域共享的请求属性键。<b>这是全组唯一的鉴权出口契约</b>：
     * 报名域（lhg）的 {@code CurrentUserResolver}、签到域（lqk）的同名类都按这两个键读取，
     * 三个域因此不需要互相依赖对方的上下文类。
     * <p>
     * 用 request attribute 而不是只放 ThreadLocal，是因为组员的解析器已经按 attribute 写好了；
     * 换键名等于让两个人同时改代码。
     */
    public static final String ATTR_USER_ID = "userId";
    public static final String ATTR_ROLE = "role";
    public static final String ATTR_ROLE_CODE = "roleCode";

    private final JwtUtil jwtUtil;

    @Value("${jwt.header:Authorization}")
    private String headerName;

    @Value("${jwt.prefix:Bearer }")
    private String tokenPrefix;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // 预检请求不带 Authorization，直接放行，否则浏览器跨域直接失败
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }

        String raw = request.getHeader(headerName);
        if (raw == null || raw.isBlank()) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }

        String token = stripPrefix(raw);
        LoginUser user = jwtUtil.parse(token);
        if (user == null) {
            throw new BizException(ResultCode.TOKEN_INVALID);
        }

        UserContext.set(user);
        // 再发布一份到 request 上，供组员的 CurrentUserResolver 读取（见类注释的契约说明）
        publishToRequest(request, user);
        return true;
    }

    /**
     * 把登录态写进 request attribute。
     *
     * <p>{@code role} 写的是 {@link Role} 枚举常量名（STUDENT / ORGANIZER / ADMIN），
     * 不是中文描述，也不是"teacher"这类同义词——报名域早期按 "TEACHER" 判定主讲人，
     * 与枚举名不一致会让主办方在审核/转正接口上被当成学生拦掉，且不报错。
     * 这类"静默降权"最难排查，所以口径统一在枚举上，谁要判断角色就去比枚举。</p>
     */
    private void publishToRequest(HttpServletRequest request, LoginUser user) {
        request.setAttribute(ATTR_USER_ID, user.id());
        request.setAttribute(ATTR_ROLE_CODE, user.roleCode());
        Role role = Role.ofNullable(user.roleCode());
        request.setAttribute(ATTR_ROLE, role == null ? null : role.name());
    }

    /**
     * 必须清空。Tomcat 线程是复用的，漏了这一步会让下一个请求读到上一个用户的身份，
     * 是越权级别的漏洞而不是"小瑕疵"。
     */
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserContext.clear();
    }

    /**
     * 去掉 Bearer 前缀。前缀大小写不敏感（有的客户端发 {@code bearer}），
     * 也兼容前端直接把裸 token 塞进 header 的情况，避免调试时白疼一次。
     */
    private String stripPrefix(String raw) {
        String value = raw.trim();
        if (tokenPrefix != null && !tokenPrefix.isBlank()
                && value.regionMatches(true, 0, tokenPrefix, 0, tokenPrefix.length())) {
            return value.substring(tokenPrefix.length()).trim();
        }
        return value;
    }
}
