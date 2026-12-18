package com.lecturesignplatform.venue.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.lecturesignplatform.common.cache.RedisCacheHelper;
import com.lecturesignplatform.common.context.UserContext;
import com.lecturesignplatform.common.enums.Role;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 可视化统计：给管理端 / 教师端的图表供货。
 *
 * <p><b>为什么不复用 {@code StatsService}：</b>那边是"卡片数字"，这里要的是"图表数据集"
 * （饼图的 name/value 对、条形图的多系列对齐数组）。两者聚合口径相同但形状完全不同，
 * 混在一起会把原来的接口改坏。所以单独一个 Service，只读不写，走 JdbcTemplate 直查，
 * 不引入新的 Mapper 和 XML。</p>
 *
 * <p>权限：仅主办方（2）与管理员（3）可看，学生调会被拒——统计是管理视角的东西。</p>
 *
 * @author lhg（本次新增：图表数据）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StatsVisualService {

    private final JdbcTemplate jdbcTemplate;
    private final RedisCacheHelper cache;

    /** 图表缓存 60 秒：统计口径是"分钟级"就够，百万级聚合没必要每次点都全表算一遍 */
    private static final Duration CACHE_TTL = Duration.ofSeconds(60);

    /** 状态分布口径/名称变更后换 key，避免命中旧缓存里仍叫「已报名」的数据 */
    private static final String KEY_STATUS = "stats:visual:status:v2";
    private static final String KEY_BY_LECTURE = "stats:visual:bylecture:v3";
    private static final String KEY_VENUE = "stats:visual:venue:v2";
    private static final String KEY_HOURLY = "stats:visual:hourly";

    /** 占住名额的报名状态，与 RegistrationService 的口径保持一致 */
    private static final String HOLDING_STATUS = "('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','ARCHIVED')";

    /**
     * "报过名"的口径：占住名额的 + 未到场（NO_SHOW）。
     *
     * <p>算到场率时必须把 NO_SHOW 放进分母，否则"报了名没来"的人凭空消失，
     * 单场到场率会被算成 100%（2026-12-16 修：原来这里用了 HOLDING_STATUS）。</p>
     */
    private static final String REGISTERED_STATUS =
            "('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW','ARCHIVED')";

    /**
     * 报名状态分布（饼图）：按报名单<b>当前所处状态</b>统计人数，各状态互斥，每张报名单只计一次。
     *
     * <p>2026-12-18 修正：原先把 REGISTERED 直接命名为「已报名」，和「已签到」并排展示时
     * 很容易被理解成"报名总人数"，看起来像 已报名 ≠ 已签到 + 未到场 的口径矛盾。
     * 实际上这里没有任何累计口径：REGISTERED 仅指"已占名额但还没签到"的那部分人
     * （讲座未开始或刚开始还没核销），已签到 / 已听讲 / 已评价 / 已归档 的人都不再计入它。
     * 因此把该标签改为「待签到」，与其它状态一样只描述当前阶段。</p>
     */
    public List<Map<String, Object>> statusDistribution() {
        requireManager();
        return cache.getOrLoad(KEY_STATUS, CACHE_TTL,
                new TypeReference<List<Map<String, Object>>>() { }, this::statusDistributionFromDb);
    }

    /** 饼图切片展示顺序：按报名生命周期推进排列，避免 GROUP BY 的字母序把语义打乱 */
    private static final List<String> STATUS_ORDER = List.of(
            "REGISTERED", "CHECKED_IN", "ATTENDED", "EVALUATED", "ARCHIVED",
            "NO_SHOW", "CANCELLED", "WAITLISTED"
    );

    private List<Map<String, Object>> statusDistributionFromDb() {
        String sql = """
                SELECT status, COUNT(*) AS cnt
                  FROM registration
                 WHERE deleted = 0
                 GROUP BY status
                """;
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbcTemplate.queryForList(sql)) {
            counts.put(String.valueOf(row.get("status")), ((Number) row.get("cnt")).longValue());
        }
        List<Map<String, Object>> result = new ArrayList<>(counts.size());
        for (String code : STATUS_ORDER) {
            Long cnt = counts.remove(code);
            if (cnt != null) {
                result.add(statusItem(code, cnt));
            }
        }
        // 防御：将来若新增了枚举值但没补进 STATUS_ORDER，也不要把它从图里漏掉
        for (Map.Entry<String, Long> rest : counts.entrySet()) {
            result.add(statusItem(rest.getKey(), rest.getValue()));
        }
        return result;
    }

    private Map<String, Object> statusItem(String code, long cnt) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("code", code);
        item.put("name", statusName(code));
        item.put("value", cnt);
        return item;
    }

    /**
     * 每场讲座的报名 vs 签到（条形图，双系列）。
     *
     * <p>返回结构特意做成"三个等长数组"而不是"对象数组"：ECharts 的 series
     * 更适应列式数据，前端不用再 map 一次。</p>
     */
    public Map<String, Object> checkinByLecture(Integer limit) {
        requireManager();
        int top = limit == null || limit <= 0 || limit > 50 ? 8 : limit;
        return cache.getOrLoad(KEY_BY_LECTURE + top, CACHE_TTL,
                new TypeReference<Map<String, Object>>() { }, () -> checkinByLectureFromDb(top));
    }

    private Map<String, Object> checkinByLectureFromDb(int top) {
        // 百万级数据下不能写"对 lecture 全表逐行算子查询再排序"：30 万场讲座会把连接池占死。
        // 改成先在 registration 上按 lecture_id 聚合取前 N，再回表拿标题，聚合量从 30 万降到 1 次分组。
        String sql = """
                SELECT l.id,
                       l.title,
                       l.capacity,
                       t.registered,
                       (SELECT COUNT(*) FROM checkin_record c
                         WHERE c.lecture_id = l.id AND c.deleted = 0) AS checked_in
                  FROM (SELECT r.lecture_id, COUNT(*) AS registered
                          FROM registration r
                          JOIN lecture l2 ON l2.id = r.lecture_id
                         WHERE r.deleted = 0 AND r.status IN %s
                           -- 只统计已经结束的讲座：报名中/未开始的场次签到数必然是 0，混进来会把到场率拉成 0
                           AND l2.deleted = 0 AND l2.end_time <= NOW()
                         GROUP BY r.lecture_id
                         ORDER BY registered DESC
                         LIMIT ?) t
                  JOIN lecture l ON l.id = t.lecture_id
                 WHERE l.deleted = 0
                 ORDER BY t.registered DESC, l.start_time DESC
                """.formatted(REGISTERED_STATUS);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql, top);
        List<String> titles = new ArrayList<>();
        List<Long> registered = new ArrayList<>();
        List<Long> checkedIn = new ArrayList<>();
        List<Double> rates = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            long reg = ((Number) row.get("registered")).longValue();
            long ck = ((Number) row.get("checked_in")).longValue();
            ids.add(((Number) row.get("id")).longValue());
            titles.add(shortTitle(String.valueOf(row.get("title"))));
            registered.add(reg);
            checkedIn.add(ck);
            // 封顶 100%：数据库里极少数脏签到记录会让签到数略大于报名数，不能显示成 100.1%
            rates.add(reg == 0 ? 0.0 : Math.min(100.0, Math.round(ck * 1000.0 / reg) / 10.0));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("lectureIds", ids);
        result.put("titles", titles);
        result.put("registered", registered);
        result.put("checkedIn", checkedIn);
        result.put("rates", rates);
        return result;
    }

    /**
     * 场地使用情况（横向条形 + 容量对比）：每个场地的容量、被安排的讲座数、累计报名人数。
     *
     * <p><b>口径修正（2026-12-16）：</b>原来的 usageRate 直接拿"该场地历史累计报名数 ÷ 容量"，
     * 一个场地排了 4.8 万场讲座、累计报名 14.6 万人，容量只有 60，算出来 244280%，
     * 图表直接没法看。累计报名量是"场次 × 每场人数"，天然会超过容量很多倍，
     * 它跟容量根本不是同一个量纲。</p>
     *
     * <p>现在拆成两个都说得清的数：</p>
     * <ul>
     *   <li>{@code avgRegistered}：平均每场报名人数（累计报名 ÷ 场次数），和容量同量纲；</li>
     *   <li>{@code usageRate}：平均每场上座率 = 平均每场报名 ÷ 容量 × 100，封顶 100%。</li>
     * </ul>
     */
    public List<Map<String, Object>> venueUsage() {
        requireManager();
        return cache.getOrLoad(KEY_VENUE, CACHE_TTL,
                new TypeReference<List<Map<String, Object>>>() { }, this::venueUsageFromDb);
    }

    private List<Map<String, Object>> venueUsageFromDb() {
        String sql = """
                SELECT v.id,
                       v.name,
                       v.capacity,
                       v.grid_rows * v.grid_cols AS seat_count,
                       (SELECT COUNT(*) FROM lecture l
                         WHERE l.venue_id = v.id AND l.deleted = 0) AS lecture_count,
                       (SELECT COUNT(*) FROM registration r
                          JOIN lecture l2 ON l2.id = r.lecture_id
                         WHERE l2.venue_id = v.id AND l2.deleted = 0
                           AND r.deleted = 0 AND r.status IN %s) AS registered
                  FROM venue v
                 WHERE v.deleted = 0
                 ORDER BY v.capacity ASC
                """.formatted(HOLDING_STATUS);

        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            long capacity = ((Number) row.get("capacity")).longValue();
            long registered = ((Number) row.get("registered")).longValue();
            long lectureCount = ((Number) row.get("lecture_count")).longValue();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("venueId", ((Number) row.get("id")).longValue());
            item.put("venueName", String.valueOf(row.get("name")));
            item.put("capacity", capacity);
            item.put("seatCount", ((Number) row.get("seat_count")).longValue());
            item.put("lectureCount", lectureCount);
            item.put("registered", registered);
            // 平均每场报名人数：累计报名 ÷ 场次数，与容量同量纲
            double avgRegistered = lectureCount == 0 ? 0.0 : Math.round(registered * 10.0 / lectureCount) / 10.0;
            item.put("avgRegistered", avgRegistered);
            // 平均每场上座率：平均每场报名 ÷ 容量，封顶 100%（超卖不是"使用率 200%"）
            double usage = capacity <= 0 || avgRegistered <= 0
                    ? 0.0
                    : Math.min(100.0, Math.round(avgRegistered * 1000.0 / capacity) / 10.0);
            item.put("usageRate", usage);
            result.add(item);
        }
        return result;
    }

    /**
     * 签到时间分布（柱状图）：按小时看观众几点进场，主办方据此决定提前多久开门。
     */
    public List<Map<String, Object>> checkinHourly() {
        requireManager();
        return cache.getOrLoad(KEY_HOURLY, CACHE_TTL,
                new TypeReference<List<Map<String, Object>>>() { }, this::checkinHourlyFromDb);
    }

    private List<Map<String, Object>> checkinHourlyFromDb() {
        String sql = """
                SELECT HOUR(checkin_time) AS h, COUNT(*) AS cnt
                  FROM checkin_record
                 WHERE deleted = 0
                 GROUP BY HOUR(checkin_time)
                 ORDER BY h
                """;
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql);
        List<Map<String, Object>> result = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            int hour = ((Number) row.get("h")).intValue();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("hour", hour);
            item.put("label", String.format("%02d:00", hour));
            item.put("value", ((Number) row.get("cnt")).longValue());
            result.add(item);
        }
        return result;
    }

    // ------------------------------------------------------------------

    /**
     * 缓存预热。
     *
     * <p>百万级数据下，"报名状态分布"要扫 120 万行，实测 6~8 秒。用户点开统计页等 8 秒体验很差，
     * 所以由定时任务在后台把这 4 张图先算好写进 Redis，用户来的时候直接命中缓存（毫秒级）。
     * 这里<b>绕开权限校验</b>，只给内部定时任务调用，不要从 Controller 暴露。</p>
     */
    public void warmCache() {
        cache.getOrLoad(KEY_STATUS, CACHE_TTL,
                new TypeReference<List<Map<String, Object>>>() { }, this::statusDistributionFromDb);
        cache.getOrLoad(KEY_BY_LECTURE + 8, CACHE_TTL,
                new TypeReference<Map<String, Object>>() { }, () -> checkinByLectureFromDb(8));
        cache.getOrLoad(KEY_VENUE, CACHE_TTL,
                new TypeReference<List<Map<String, Object>>>() { }, this::venueUsageFromDb);
        cache.getOrLoad(KEY_HOURLY, CACHE_TTL,
                new TypeReference<List<Map<String, Object>>>() { }, this::checkinHourlyFromDb);
    }

    private void requireManager() {
        int role = UserContext.currentRoleCode();
        if (role != Role.ADMIN.getCode() && role != Role.ORGANIZER.getCode()) {
            throw new BizException(ResultCode.FORBIDDEN, "统计图表仅主办方与管理员可见");
        }
    }

    private String statusName(String code) {
        return switch (code) {
            // 注意：REGISTERED 只表示「当前停在已报名、还没签到」，不是报名总人数
            case "REGISTERED" -> "待签到";
            case "WAITLISTED" -> "候补中";
            case "CHECKED_IN" -> "已签到";
            case "ATTENDED" -> "已听讲";
            case "EVALUATED" -> "已评价";
            case "ARCHIVED" -> "已归档";
            case "CANCELLED" -> "已取消";
            case "NO_SHOW" -> "未到场";
            default -> code;
        };
    }

    /** 讲座标题太长会把柱状图 X 轴撑爆，截断到 8 个字 */
    private String shortTitle(String title) {
        if (title == null) {
            return "";
        }
        return title.length() <= 8 ? title : title.substring(0, 8) + "…";
    }
}
