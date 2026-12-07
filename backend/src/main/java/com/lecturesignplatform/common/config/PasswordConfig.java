package com.lecturesignplatform.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 密码编码器。<b>本文件由 zjx 独占维护。</b>
 *
 * <p><b>依赖边界（务必看清）：</b>本项目只引入 {@code spring-security-crypto} 这个"工具包"，
 * <b>没有</b>引入 {@code spring-boot-starter-security}。后者一旦进来，Spring Boot 会自动装配
 * 一整条默认安全过滤链，所有接口立刻变成 401 并要求 Basic 认证，还会打印一串随机密码，
 * 与本项目自建的 {@code JwtInterceptor} 冲突。</p>
 *
 * <p>所以这里只是把 BCrypt 算法当工具用，不做任何认证授权配置。</p>
 *
 * <p><b>为什么强度保持默认 10：</b>{@code sys_user} 的种子数据密文是用 strength=10 生成的
 * （{@code $2a$10$} 前缀）。BCrypt 的校验是从密文里读强度的，所以即使这里改成 12 也能验过旧密文，
 * 但新注册用户会写 12 的密文，同一列混两种强度。保持 10 是为了库里口径一致，便于排查。</p>
 */
@Configuration
public class PasswordConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
