package com.lecturesignplatform;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 讲座签到与反馈平台 - 启动类。
 *
 * <p>本项目按业务域分包，每个域内部统一分层：
 * {@code controller / service / mapper / entity / dto}。
 * 新增业务域时请在 {@code com.lecturesignplatform} 下平级建包，不要嵌套到别人的域里。</p>
 *
 * <p>{@code @EnableScheduling}：未签到自动取消（每 10 分钟）与统计缓存预热（每 2 分钟）依赖它。</p>
 */
@EnableScheduling
@SpringBootApplication
@MapperScan("com.lecturesignplatform.**.mapper")
public class LectureSignPlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(LectureSignPlatformApplication.class, args);
    }
}
