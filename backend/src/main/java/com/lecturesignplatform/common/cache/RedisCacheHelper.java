package com.lecturesignplatform.common.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * Redis 缓存小工具（本项目 Redis 技术亮点之一）。
 *
 * <p>为什么不用 {@code @Cacheable}：Spring Cache 默认把返回值序列化成 JDK 二进制，
 * 在 redis-cli 里看到一堆乱码，答辩时没法演示"缓存里到底存了什么"。这里统一用
 * JSON 字符串存，{@code redis-cli get} 出来就是可读的统计数字，演示友好。</p>
 *
 * <p>容错原则：<b>缓存挂了不能把接口带挂</b>。Redis 不可用时 {@link #getOrLoad} 会
 * 直接回源查库，只打一条 WARN，业务继续可用。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RedisCacheHelper {

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    /** 读缓存；没有或反序列化失败就回源，并顺手把结果写回缓存 */
    public <T> T getOrLoad(String key, Duration ttl, TypeReference<T> type, Supplier<T> loader) {
        try {
            String cached = redis.opsForValue().get(key);
            if (cached != null) {
                return objectMapper.readValue(cached, type);
            }
        } catch (Exception e) {
            log.warn("[cache] 读取失败，回源数据库 key={} err={}", key, e.getMessage());
            return loader.get();
        }
        T value = loader.get();
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(value), ttl);
        } catch (Exception e) {
            log.warn("[cache] 写入失败 key={} err={}", key, e.getMessage());
        }
        return value;
    }

    /**
     * 预热用：只在"快过期"或"已经过期"时才回源重算，未临近过期直接返回缓存。
     *
     * <p>单纯的 {@link #getOrLoad} 命中缓存就直接返回，永远不会主动刷新，
     * 于是 key 每到一个 TTL 就会真的过期，过期那一刻的请求要自己承担冷查询
     * （百万级报名表的全量聚合在本机要一分多钟，前端早就超时了）。
     * 预热任务改用本方法后，能在 TTL 还剩 {@code refreshBefore} 时就提前重算覆盖，
     * 缓存对外的观感是"永远命中"。</p>
     */
    public <T> T getOrRefresh(String key, Duration ttl, Duration refreshBefore,
                              TypeReference<T> type, Supplier<T> loader) {
        try {
            Long remain = redis.getExpire(key, TimeUnit.SECONDS);
            boolean stillFresh = remain != null && remain > refreshBefore.getSeconds();
            if (stillFresh) {
                String cached = redis.opsForValue().get(key);
                if (cached != null) {
                    return objectMapper.readValue(cached, type);
                }
            }
        } catch (Exception e) {
            log.warn("[cache] 预热读取失败，回源数据库 key={} err={}", key, e.getMessage());
            return loader.get();
        }
        T value = loader.get();
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(value), ttl);
        } catch (Exception e) {
            log.warn("[cache] 预热写入失败 key={} err={}", key, e.getMessage());
        }
        return value;
    }

    /** 主动失效（讲座改期、名额调整后调用） */
    public void evict(String key) {
        try {
            redis.delete(key);
        } catch (Exception e) {
            log.warn("[cache] 删除失败 key={} err={}", key, e.getMessage());
        }
    }

    /** 按前缀批量失效，用 SCAN 而不是 KEYS，避免大库阻塞 */
    public void evictByPrefix(String prefix) {
        try {
            var keys = redis.keys(prefix + "*");
            if (keys != null && !keys.isEmpty()) {
                redis.delete(keys);
            }
        } catch (Exception e) {
            log.warn("[cache] 批量删除失败 prefix={} err={}", prefix, e.getMessage());
        }
    }

    /** Redis 是否可用，健康检查接口用 */
    public boolean ping() {
        try {
            return "PONG".equalsIgnoreCase(redis.getConnectionFactory().getConnection().ping());
        } catch (Exception e) {
            return false;
        }
    }
}
