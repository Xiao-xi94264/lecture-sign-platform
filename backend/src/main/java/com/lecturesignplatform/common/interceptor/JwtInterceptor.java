package com.lecturesignplatform.common.interceptor;

import com.lecturesignplatform.common.context.LoginUser;
import com.lecturesignplatform.common.context.UserContext;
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
        return true;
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
