package com.lecturesignplatform.health;

import com.lecturesignplatform.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 健康检查。骨架阶段就靠它验证"后端真的起来了、数据库真的连上了"。
 *
 * <p>这个接口同时是 Docker 课程 A3（探针）的落点：
 * K8s 的 {@code readinessProbe} / {@code livenessProbe} 指向 {@code /api/health}，
 * 所以它必须<b>轻量、不查大表、不依赖登录</b>。这里只做一次
 * {@code SELECT 1} 验证连接池可用。</p>
 *
 * <p>完整路径是 {@code /api/health}（{@code server.servlet.context-path=/api} 已在
 * application.yml 配好，所以这里只写到 {@code /health}）。</p>
 */
@Slf4j
@Tag(name = "健康检查")
@RestController
@RequestMapping("/health")
@RequiredArgsConstructor
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final com.lecturesignplatform.common.cache.RedisCacheHelper redisCacheHelper;

    @Operation(summary = "服务健康状态")
    @GetMapping
    public Result<Map<String, Object>> health() {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("service", "lecture-sign-platform-backend");
        data.put("time", LocalDateTime.now());
        data.put("database", checkDatabase());
        // Redis 是可选依赖：DOWN 只用于观测，不参与存活判定
        data.put("redis", redisCacheHelper.ping() ? "UP" : "DOWN");
        return Result.ok(data);
    }

    private String checkDatabase() {
        try {
            Integer one = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return (one != null && one == 1) ? "UP" : "DOWN";
        } catch (Exception e) {
            log.error("数据库健康检查失败", e);
            return "DOWN";
        }
    }
}
