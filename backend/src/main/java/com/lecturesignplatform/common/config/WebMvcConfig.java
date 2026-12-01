package com.lecturesignplatform.common.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web 层配置。<b>本文件由 zjx 独占维护。</b>
 *
 * <p>开发阶段前端跑在 5173，后端跑在 8080，属于跨域。正常的策略是让 Vite 的
 * {@code server.proxy} 转发（见 {@code frontend/vite.config.js}），这样浏览器认为同源，
 * 根本不会触发 CORS，也不用后端做任何配置。</p>
 *
 * <p>这里额外放开 CORS 只是为了"有人直接用 Postman / 浏览器地址栏调 8080"以及
 * 答辩现场直连演示的场景。生产环境走 Nginx 反代同源，这段配置不会起作用，
 * 所以不构成安全问题。</p>
 *
 * <p>注意必须用 {@code allowedOriginPatterns} 而不是 {@code allowedOrigins("*")}：
 * 后者与 {@code allowCredentials(true)} 同时使用会抛
 * "When allowCredentials is true, allowedOrigins cannot contain the special value '*'",
 * 启动直接失败。</p>
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*")
                .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS")
                .allowedHeaders("*")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
