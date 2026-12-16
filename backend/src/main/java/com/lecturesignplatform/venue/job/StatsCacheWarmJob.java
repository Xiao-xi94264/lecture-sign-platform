package com.lecturesignplatform.venue.job;

import com.lecturesignplatform.stats.service.StatsService;
import com.lecturesignplatform.venue.service.StatsVisualService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 统计缓存预热任务。
 *
 * <p>百万级报名表上"报名状态分布"这类全量聚合实测要 6~8 秒（缓冲池回落到默认 128MB 时会到 20 秒以上），
 * 直接打到页面上就是首屏一直转圈甚至超时。这里每 2 分钟在后台跑一遍，
 * 把四张统计图和总览卡片的结果写进 Redis（总览 TTL 10 分钟 &gt; 预热间隔，保证一直是热的）。</p>
 *
 * <p>启动后 20 秒先跑一次，避免刚起服务时第一屏统计是冷的。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class StatsCacheWarmJob {

    private final StatsVisualService statsVisualService;
    private final StatsService statsService;

    @Scheduled(initialDelay = 5_000, fixedDelay = 120_000)
    public void warm() {
        long t0 = System.currentTimeMillis();
        // 先刷总览卡片：管理端一进 /home 就要这六个数，最容易被"加载中"卡住的就是它。
        try {
            statsService.warmOverviewCache();
            log.debug("[统计缓存] 总览预热完成，耗时 {} ms", System.currentTimeMillis() - t0);
        } catch (Exception e) {
            // 预热失败不影响任何接口：下次请求会自己回源
            log.warn("[统计缓存] 总览预热失败：{}", e.getMessage());
        }
        try {
            statsService.warmAttendanceRateCache();
        } catch (Exception e) {
            log.warn("[统计缓存] 到场率预热失败：{}", e.getMessage());
        }
        try {
            statsVisualService.warmCache();
            log.debug("[统计缓存] 图表预热完成，耗时 {} ms", System.currentTimeMillis() - t0);
        } catch (Exception e) {
            log.warn("[统计缓存] 图表预热失败：{}", e.getMessage());
        }
    }
}
