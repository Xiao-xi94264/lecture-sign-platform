package com.lecturesignplatform.common.cache;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collections;
import java.util.UUID;

/**
 * 基于 Redis 的分布式锁（SET NX PX + Lua 原子释放）。
 *
 * <p>本项目用在报名接口上，和数据库的 {@code SELECT ... FOR UPDATE} 组成"两级锁"：</p>
 * <ol>
 *   <li>Redis 锁：拦住同一讲座的瞬时并发，绝大多数请求在应用层就被挡掉，不用打到数据库；</li>
 *   <li>InnoDB 行锁：兜底。即使 Redis 挂了/锁过期，数据库的 next-key 锁仍然保证不超卖。</li>
 * </ol>
 *
 * <p>释放时用 Lua 校验 value 再删，避免"锁过期后误删别人的锁"这种经典事故。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisLock {

    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('get', KEYS[1]) == ARGV[1] then return redis.call('del', KEYS[1]) else return 0 end",
            Long.class);

    private final StringRedisTemplate redis;

    /**
     * 尝试加锁，拿不到立刻返回 null（不排队，直接告诉前端"稍后再试"，比长时间等待更友好）。
     *
     * @return 成功返回持有凭证（释放时用），失败返回 null
     */
    public String tryLock(String key, Duration ttl) {
        String token = UUID.randomUUID().toString();
        try {
            Boolean ok = redis.opsForValue().setIfAbsent(key, token, ttl);
            return Boolean.TRUE.equals(ok) ? token : null;
        } catch (Exception e) {
            // Redis 不可用时降级放行，交给数据库行锁兜底，不能因为这个把报名功能停掉
            log.warn("[lock] Redis 不可用，降级为仅数据库行锁 key={} err={}", key, e.getMessage());
            return "DEGRADED";
        }
    }

    public void unlock(String key, String token) {
        if (token == null || "DEGRADED".equals(token)) {
            return;
        }
        try {
            redis.execute(UNLOCK_SCRIPT, Collections.singletonList(key), token);
        } catch (Exception e) {
            log.warn("[lock] 释放失败 key={} err={}", key, e.getMessage());
        }
    }
}
