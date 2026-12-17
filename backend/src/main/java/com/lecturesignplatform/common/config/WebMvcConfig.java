package com.lecturesignplatform.common.config;

import com.lecturesignplatform.common.interceptor.JwtInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层配置。<b>本文件由 zjx 独占维护。</b>
 *
 * <p>两件事：跨域（CORS）和登录态拦截器注册。两者都是"全局只此一处"的配置，
 * 组员不要各自再加，否则会出现同一个请求被拦两次、或 CORS 头重复导致浏览器报
 * "multiple values" 的问题。</p>
 *
 * <p>开发阶段前端跑在 5173，后端跑在 8080，属于跨域。正常策略是让 Vite 的
 * {@code server.proxy} 转发（见 {@code frontend/vite.config.js}），这样浏览器认为同源，
 * 根本不会触发 CORS。这里放开 CORS 只是为了"有人直接用 Postman / 浏览器地址栏调 8080"
 * 以及答辩现场直连演示的场景。生产走 Nginx 反代同源，这段配置不会起作用。</p>
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final JwtInterceptor jwtInterceptor;

    /**
     * 登录态拦截器。
     *
     * <p><b>路径写法：</b>{@code addPathPatterns} / {@code excludePathPatterns} 里的路径
     * <b>不含 context-path</b>。本项目 context-path 是 {@code /api}，DispatcherServlet
     * 拿到的已经是剥掉 {@code /api} 的路径，所以这里写 {@code /auth/login}，
     * 写 {@code /api/auth/login} 反而永远匹配不上——这是最容易踩的一个坑。</p>
     *
     * <p><b>白名单每一项的存在理由：</b></p>
     * <ul>
     *   <li>{@code /auth/login}、{@code /auth/register} —— 尚未登录，不可能带 token</li>
     *   <li>{@code /health} —— K8s 的 liveness/readiness 探针不会带 Authorization 头，
     *       拦掉会导致 Pod 永远 NotReady、滚动更新卡死</li>
     *   <li>{@code /doc.html}、{@code /webjars/**}、{@code /v3/api-docs/**}、
     *       {@code /swagger-ui/**}、{@code /swagger-resources/**}、{@code /favicon.ico}
     *       —— Knife4j 文档页的静态资源与 JSON 描述，拦截了文档打不开</li>
     *   <li>{@code /error} —— 错误转发路径。拦掉会把真实的 404/500 掩盖成 401，
     *       排查问题时会被误导</li>
     * </ul>
     *
     * <p>预检请求 {@code OPTIONS} 不在白名单里，交给拦截器内部放行：预检走的是真实业务路径，
     * 不属于"白名单接口"，放白名单会顺手把该路径整条放开。</p>
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(jwtInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns(
                        "/auth/login",
                        "/auth/register",
                        "/auth/password-reset",
                        "/auth/password-reset/**",
                        "/health",
                        "/health/**",
                        "/doc.html",
                        "/webjars/**",
                        "/v3/api-docs/**",
                        "/swagger-ui/**",
                        "/swagger-resources/**",
                        "/favicon.ico",
                        "/error"
                );
    }

    /**
     * 跨域配置。
     *
     * <p>注意两点：</p>
     * <ol>
     *   <li>必须用 {@code allowedOriginPatterns} 而不是 {@code allowedOrigins("*")}：
     *       后者与 {@code allowCredentials(true)} 同时使用会抛
     *       "When allowCredentials is true, allowedOrigins cannot contain the special value '*'"
     *       启动直接失败。</li>
     *   <li>路径写 {@code /**} 而不是 {@code /api/**}。CORS 的路径匹配同样不含 context-path，
     *       写 {@code /api/**} 等于在找 {@code /api/api/**}，实际一个请求都匹配不上，
     *       配置看起来存在但完全没生效。</li>
     * </ol>
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
