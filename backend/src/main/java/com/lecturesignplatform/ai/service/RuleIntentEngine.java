package com.lecturesignplatform.ai.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.lecturesignplatform.ai.service.SemanticCatalog.ATTENDED_STATUS_SQL;
import static com.lecturesignplatform.ai.service.SemanticCatalog.EXPECTED_STATUS_SQL;
import static com.lecturesignplatform.ai.service.SemanticCatalog.OCCUPIED_STATUS_SQL;

/**
 * 规则意图引擎：把中文问题翻译成一条预置的规范查询。
 *
 * <p><b>为什么先做规则而不是直接上大模型</b>：答辩现场的网络、API key、模型限流都是
 * 不可控变量，一个演示到一半转圈的系统等于没做。规则引擎离线、毫秒级、结果确定，
 * 先把"能问、能答、能追溯"这条链跑通；大模型的 {@code LlmSqlClient} 挂在同一个
 * {@link CanonicalQuery} 出口上，配了 key 就切过去，守卫和执行层一行不改。</p>
 *
 * <p><b>为什么用词表打分而不是正则硬匹配</b>：用户不会按模板说话。"报名最多的十场"
 * "哪几场最火""热门讲座排行"表达同一件事。给每个业务概念配一组同义词并设权重，
 * 按累计得分取最高，比写十几个正则更耐改——加一个新说法只是往词表里加一行。</p>
 *
 * <p><b>安全上的关键决定</b>：用户输入<b>只参与打分</b>，除了被解析出来的整数
 * （topN、days，已 clamp 到安全区间）之外，任何字符都不会进入 SQL 文本。
 * 这不是"转义得好"，而是根本没给它进去的机会。</p>
 */
@Slf4j
@Component
public class RuleIntentEngine {

    /** 识别"前 10""排名前五"这类数量 */
    private static final Pattern TOP_N_PATTERN =
            Pattern.compile("(?:前|top\\s*|排名前)\\s*(\\d{1,2}|[一二三四五六七八九十]{1,3})",
                    Pattern.CASE_INSENSITIVE);

    /** 识别"最近 30 天""近两周""最近一个月"这类时间窗 */
    private static final Pattern DAYS_PATTERN =
            Pattern.compile("(?:最近|近|过去)\\s*(\\d{1,3}|[一二三四五六七八九十]{1,3})\\s*(?:天|日)");

    private static final Pattern DAYS_WEEK_PATTERN =
            Pattern.compile("(?:最近|近|过去)\\s*(?:一|1)?\\s*个?\\s*(?:周|星期)");

    private static final Pattern DAYS_MONTH_PATTERN =
            Pattern.compile("(?:最近|近|过去)\\s*(?:一|1)?\\s*个?\\s*月");

    /** topN 安全区间：1~50。再大结果看不完，也容易被当成"把库拖走" */
    private static final int MAX_TOP_N = 50;

    /**
     * 写意图词表：出现这些词就直接拒绝，连 SQL 都不生成。
     *
     * <p>实测踩到的坑：问"帮我改一下学生的密码"，规则引擎命中了"学生"这条规则（权重 3 刚好过线），
     * 生成了一条合法的只读查询并执行成功——回答本身没错，但答非所问，而且这种"看似答上了"
     * 比明确拒绝更危险。所以在解析之前先挡一层：只要问题里有改/删/导出/密码这类词，
     * 一律按"超出只读能力范围"返回，不给它自由发挥的机会。</p>
     */
    private static final Pattern WRITE_INTENT = Pattern.compile(
            "(删除|删掉|删了|清除|清空|修改|改成|改为|改一下|更新|插入|写入|导出|密码"
                    + "|drop|delete|update|insert|truncate|alter|grant)",
            Pattern.CASE_INSENSITIVE);
    // "新增""添加"故意不拦：'最近 30 天新增多少报名' 是纯查询，把它们写进词表会误杀（实测踩过）。

    public static boolean hasWriteIntent(String q) {
        return q != null && WRITE_INTENT.matcher(q).find();
    }

    /** 时间窗安全区间：1~365 天 */
    private static final int MAX_DAYS = 365;

    /** 打分低于这个值就认"没听懂"，宁可说不知道也不猜 */
    private static final int MIN_SCORE = 3;

    private static final List<Rule> RULES = buildRules();

    /**
     * 解析问题。返回空表示"没听懂"，由上层给出示例问题而不是硬编一条 SQL。
     */
    public Optional<CanonicalQuery> parse(String question) {
        if (question == null || question.isBlank()) {
            return Optional.empty();
        }
        String q = question.toLowerCase().replace("　", " ").trim();

        Rule best = null;
        int bestScore = 0;
        List<String> bestHits = List.of();

        for (Rule rule : RULES) {
            int score = 0;
            List<String> hits = new ArrayList<>();
            for (Map.Entry<String, Integer> cue : rule.cues.entrySet()) {
                if (q.contains(cue.getKey())) {
                    score += cue.getValue();
                    hits.add(cue.getKey());
                }
            }
            // 同分时保留先出现的规则：列表本身按"具体 → 宽泛"排好了序
            if (score > bestScore) {
                bestScore = score;
                best = rule;
                bestHits = hits;
            }
        }

        if (best == null || bestScore < MIN_SCORE) {
            log.debug("NL2SQL 未命中模板：{}", question);
            return Optional.empty();
        }

        int topN = extractInt(TOP_N_PATTERN, q, 10, MAX_TOP_N);
        int days = extractDays(q);

        String sql = switch (best.id) {
            case "OVERVIEW" -> overviewSql();
            case "STATUS_DIST" -> statusDistSql();
            case "TOP_LECTURES" -> topLecturesSql(topN);
            case "TREND" -> trendSql(days);
            case "ATTENDANCE" -> attendanceSql(days, topN, q.contains("低") || q.contains("差") || q.contains("少"));
            case "WAITLIST" -> waitlistSql(topN);
            case "SCORE" -> scoreSql();
            case "VENUE" -> venueSql(topN);
            case "USER_TOP" -> userTopSql(topN, days);
            case "OVERSOLD" -> oversoldSql();
            case "ORGANIZER" -> organizerSql(topN);
            default -> throw new IllegalStateException("未实现的模板：" + best.id);
        };

        String chartTitle = best.title.formatted(topN, days);
        return Optional.of(new CanonicalQuery(
                best.id, best.intent, sql, List.of(), best.chart, chartTitle, new ArrayList<>(bestHits)));
    }

    // ==================================================================
    // 各模板 SQL
    // ==================================================================

    /** 总览：五个全局指标，一条语句取回，避免前端发五次请求 */
    private String overviewSql() {
        return """
                SELECT (SELECT COUNT(*) FROM lecture WHERE deleted = 0) AS `讲座总数`,
                       (SELECT COUNT(*) FROM registration WHERE deleted = 0 AND status IN %s) AS `有效报名`,
                       (SELECT COUNT(*) FROM checkin_record WHERE deleted = 0) AS `签到记录`,
                       (SELECT COUNT(*) FROM feedback WHERE deleted = 0) AS `评价总数`,
                       (SELECT ROUND(AVG(score), 2) FROM feedback WHERE deleted = 0) AS `平均评分`
                """.formatted(OCCUPIED_STATUS_SQL);
    }

    /** 状态分布：漏斗形状，按业务生命周期排序 */
    private String statusDistSql() {
        return """
                SELECT status AS `状态`,
                       CASE status WHEN 'WAITLISTED' THEN '候补中' WHEN 'REGISTERED' THEN '待签到'
                                   WHEN 'CHECKED_IN' THEN '已签到' WHEN 'ATTENDED' THEN '已听讲'
                                   WHEN 'EVALUATED' THEN '已评价' WHEN 'NO_SHOW' THEN '未到场'
                                   WHEN 'CANCELLED' THEN '已取消' ELSE '已归档' END AS `中文名`,
                       COUNT(*) AS `数量`
                FROM registration
                WHERE deleted = 0
                GROUP BY status
                ORDER BY FIELD(status, 'WAITLISTED', 'REGISTERED', 'CHECKED_IN', 'ATTENDED',
                               'EVALUATED', 'NO_SHOW', 'CANCELLED', 'ARCHIVED')
                """;
    }

    /** 报名最多的讲座：时间窗 180 天，避免把 30 万场全部聚合一遍 */
    private String topLecturesSql(int topN) {
        // 注意 SQL 里的百分号要写成 %%，因为这个 text block 会走 .formatted()，
        // 单个 % 会被当成格式说明符，直接把接口打成 UnknownFormatConversionException。
        return """
                SELECT LEFT(l.title, 30) AS `讲座`,
                       l.capacity AS `容量`,
                       COUNT(*) AS `报名人数`,
                       ROUND(COUNT(*) * 100.0 / NULLIF(l.capacity, 0), 1) AS `报名率%%`
                FROM lecture l
                JOIN registration r ON r.lecture_id = l.id AND r.deleted = 0 AND r.status IN %s
                WHERE l.deleted = 0 AND l.start_time >= DATE_SUB(NOW(), INTERVAL 180 DAY)
                GROUP BY l.id, l.title, l.capacity
                ORDER BY `报名人数` DESC
                LIMIT %d
                """.formatted(OCCUPIED_STATUS_SQL, topN);
    }

    /** 报名趋势：按天聚合，时间窗两端都卡死（数据里报名时间排到 2027 年，只卡下界会把未来算进来） */
    private String trendSql(int days) {
        return """
                SELECT DATE(applied_at) AS `日期`,
                       SUM(status <> 'CANCELLED') AS `新增报名`,
                       SUM(status = 'CANCELLED') AS `取消数`
                FROM registration
                WHERE deleted = 0
                  AND applied_at >= DATE_SUB(CURDATE(), INTERVAL %d DAY)
                  AND applied_at <  DATE_ADD(CURDATE(), INTERVAL 1 DAY)
                GROUP BY DATE(applied_at)
                ORDER BY `日期`
                """.formatted(days);
    }

    /**
     * 出勤率排行：分母含 NO_SHOW。
     *
     * <p>这是我在写统计 SQL 时踩过的坑：分母只算报名的话，未到场的人根本不在分母里，
     * 出勤率恒等于 100%，排行榜会变成"所有讲座并列第一"。所以这里显式把 NO_SHOW
     * 放进分母，并且用 HAVING 过滤掉样本太小的场次（否则 1 人报名 1 人到场就是 100%）。</p>
     */
    private String attendanceSql(int days, int topN, boolean low) {
        return """
                SELECT LEFT(l.title, 26) AS `讲座`,
                       COUNT(*) AS `应到`,
                       SUM(r.status IN %s) AS `到场`,
                       SUM(r.status = 'NO_SHOW') AS `未到场`,
                       ROUND(SUM(r.status IN %s) * 100.0 / COUNT(*), 1) AS `出勤率%%`
                FROM lecture l
                JOIN registration r ON r.lecture_id = l.id AND r.deleted = 0 AND r.status IN %s
                WHERE l.deleted = 0
                  AND l.start_time >= DATE_SUB(NOW(), INTERVAL %d DAY)
                  AND l.start_time <  NOW()
                GROUP BY l.id, l.title
                HAVING COUNT(*) >= 20
                ORDER BY `出勤率%%` %s
                LIMIT %d
                """.formatted(ATTENDED_STATUS_SQL, ATTENDED_STATUS_SQL, EXPECTED_STATUS_SQL,
                days, low ? "ASC" : "DESC", topN);
    }

    /** 候补堆积：谁最抢手、候补队列多长 */
    private String waitlistSql(int topN) {
        return """
                SELECT LEFT(l.title, 26) AS `讲座`,
                       l.capacity AS `容量`,
                       COUNT(*) AS `候补人数`,
                       MIN(r.queue_no) AS `最小候补号`
                FROM registration r
                JOIN lecture l ON l.id = r.lecture_id AND l.deleted = 0
                WHERE r.deleted = 0 AND r.status = 'WAITLISTED'
                GROUP BY l.id, l.title, l.capacity
                ORDER BY `候补人数` DESC
                LIMIT %d
                """.formatted(topN);
    }

    /** 评分分布：窗口函数算占比，MySQL 8 才有，正好作为版本要求的实证 */
    private String scoreSql() {
        return """
                SELECT score AS `分数`,
                       COUNT(*) AS `数量`,
                       ROUND(COUNT(*) * 100.0 / SUM(COUNT(*)) OVER (), 2) AS `占比%`
                FROM feedback
                WHERE deleted = 0
                GROUP BY score
                ORDER BY `分数` DESC
                """;
    }

    /** 场地承接量：先按 venue_id 聚合 lecture，再左连接场地，避免 30 万行 × 25 场的笛卡尔积 */
    private String venueSql(int topN) {
        return """
                SELECT v.name AS `场地`,
                       v.building AS `楼栋`,
                       v.capacity AS `座位数`,
                       IFNULL(t.cnt, 0) AS `承接讲座数`
                FROM venue v
                LEFT JOIN (SELECT venue_id, COUNT(*) AS cnt
                           FROM lecture WHERE deleted = 0 GROUP BY venue_id) t
                       ON t.venue_id = v.id
                WHERE v.deleted = 0
                ORDER BY `承接讲座数` DESC, v.capacity DESC
                LIMIT %d
                """.formatted(topN);
    }

    /** 学生活跃度：限制在时间窗内，否则要对 159 万行做全表分组 */
    private String userTopSql(int topN, int days) {
        return """
                SELECT u.student_no AS `学号`,
                       u.real_name AS `姓名`,
                       COUNT(*) AS `参与场次`,
                       SUM(r.status IN %s) AS `到场次数`
                FROM registration r
                JOIN sys_user u ON u.id = r.user_id AND u.deleted = 0
                WHERE r.deleted = 0
                  AND r.status IN %s
                  AND r.applied_at >= DATE_SUB(CURDATE(), INTERVAL %d DAY)
                GROUP BY u.id, u.student_no, u.real_name
                ORDER BY `参与场次` DESC, `到场次数` DESC
                LIMIT %d
                """.formatted(ATTENDED_STATUS_SQL, OCCUPIED_STATUS_SQL, days, topN);
    }

    /**
     * 超卖自检：正常情况下应返回 0，是并发控制的最终校验。
     *
     * <p>写法上把 lecture 与 registration 直接 join 再分组，而不是"先对整张
     * registration 分组再回连讲座"——后者要扫 159 万行做一次大分组，实测在
     * 8 秒超时下会被掐断。加上近 365 天的时间窗后，参与聚合的场次降到
     * 一个可控量级，同时保留"近期有没有超卖"这个真正关心的业务问题。</p>
     */
    private String oversoldSql() {
        return """
                SELECT COUNT(*) AS `超卖讲座数`
                FROM (SELECT l.id
                      FROM lecture l
                      JOIN registration r ON r.lecture_id = l.id AND r.deleted = 0 AND r.status IN %s
                      WHERE l.deleted = 0 AND l.capacity > 0
                        AND l.start_time >= DATE_SUB(NOW(), INTERVAL 365 DAY)
                      GROUP BY l.id, l.capacity
                      HAVING COUNT(*) > l.capacity) s
                """.formatted(OCCUPIED_STATUS_SQL);
    }

    /** 主办方工作量 */
    private String organizerSql(int topN) {
        return """
                SELECT u.username AS `主办方`,
                       u.real_name AS `姓名`,
                       COUNT(*) AS `发布讲座数`,
                       ROUND(AVG(l.capacity), 0) AS `平均容量`,
                       SUM(l.status = 4) AS `已结束场次`
                FROM lecture l
                JOIN sys_user u ON u.id = l.organizer_id AND u.deleted = 0
                WHERE l.deleted = 0
                GROUP BY u.id, u.username, u.real_name
                ORDER BY `发布讲座数` DESC
                LIMIT %d
                """.formatted(topN);
    }

    // ==================================================================
    // 槽位抽取
    // ==================================================================

    /** 抽取整数：支持阿拉伯数字与"五""十""二十"，取不到用默认值并 clamp */
    private int extractInt(Pattern p, String q, int def, int max) {
        Matcher m = p.matcher(q);
        if (!m.find()) {
            return def;
        }
        return clamp(cn2int(m.group(1)), def, max);
    }

    /** 时间窗：优先取"N 天"，其次识别"一周""一个月"，默认 30 天 */
    private int extractDays(String q) {
        Matcher m = DAYS_PATTERN.matcher(q);
        if (m.find()) {
            return clamp(cn2int(m.group(1)), 30, MAX_DAYS);
        }
        if (DAYS_WEEK_PATTERN.matcher(q).find()) {
            return 7;
        }
        if (DAYS_MONTH_PATTERN.matcher(q).find()) {
            return 30;
        }
        return 30;
    }

    private int clamp(int v, int def, int max) {
        if (v <= 0) {
            return def;
        }
        return Math.min(v, max);
    }

    /** 只支持 1~99，够用且不会误解析长数字 */
    private int cn2int(String s) {
        if (s == null || s.isBlank()) {
            return -1;
        }
        if (s.chars().allMatch(Character::isDigit)) {
            return Integer.parseInt(s);
        }
        Map<Character, Integer> d = Map.of('一', 1, '二', 2, '三', 3, '四', 4, '五', 5,
                '六', 6, '七', 7, '八', 8, '九', 9);
        if (s.length() == 1) {
            if (s.charAt(0) == '十') {
                return 10;
            }
            return d.getOrDefault(s.charAt(0), -1);
        }
        // 十几 / 几十 / 几十几
        if (s.charAt(0) == '十' && s.length() == 2) {
            return 10 + d.getOrDefault(s.charAt(1), 0);
        }
        if (s.length() == 3 && s.charAt(1) == '十') {
            return d.getOrDefault(s.charAt(0), 0) * 10 + d.getOrDefault(s.charAt(2), 0);
        }
        if (s.length() == 2 && s.charAt(1) == '十') {
            return d.getOrDefault(s.charAt(0), 0) * 10;
        }
        return -1;
    }

    // ==================================================================
    // 规则表
    // ==================================================================

    private static List<Rule> buildRules() {
        List<Rule> rules = new ArrayList<>();

        // 顺序即同分优先级：越具体、越容易被误判的放前面
        rules.add(new Rule("OVERSOLD", "检查是否存在报名人数超过容量的讲座",
                "table", "超卖检查（正常应为 0）",
                cues("超卖", 6, "超额", 5, "超过容量", 5, "超员", 5, "容量溢出", 5)));

        rules.add(new Rule("WAITLIST", "按候补人数给讲座排序，看谁最抢手",
                "bar", "候补人数 Top %d",
                cues("候补", 6, "排队", 4, "抢不到", 3, "waitlist", 5, "名额紧张", 4)));

        rules.add(new Rule("ATTENDANCE", "按出勤率给讲座排序（分母含未到场）",
                "bar", "出勤率排行（近 %2$d 天，Top %1$d）",
                cues("出勤率", 6, "到场率", 6, "签到率", 5, "出勤", 4,
                        "未到场", 4, "爽约", 4, "没人来", 4, "缺席", 4)));

        rules.add(new Rule("SCORE", "统计评价分数分布与平均分",
                "pie", "评分分布",
                cues("评分", 6, "评价", 3, "满意度", 5, "好评", 5, "分数", 3, "打分", 4)));

        rules.add(new Rule("STATUS_DIST", "统计报名在各状态上的分布",
                "bar", "报名状态分布",
                cues("状态分布", 5, "各状态", 4, "漏斗", 4, "报名情况", 3, "分布", 2, "状态", 2)));

        rules.add(new Rule("TOP_LECTURES", "按报名人数给讲座排名",
                "bar", "报名人数 Top %d",
                cues("报名最多", 5, "最火", 4, "热门", 4, "最多", 3, "排名", 3,
                        "排行", 3, "top", 3, "受欢迎", 4, "抢手", 3, "报名人数", 3)));

        rules.add(new Rule("USER_TOP", "按参与场次给学生排名",
                "bar", "学生活跃度 Top %d（近 %2$d 天）",
                cues("学生", 3, "参与", 3, "活跃", 4, "积极分子", 4, "谁参加", 4, "参与场次", 4)));

        rules.add(new Rule("TREND", "按天统计报名新增与取消",
                "line", "近 %2$d 天报名趋势",
                cues("趋势", 5, "走势", 4, "每天", 4, "每日", 4, "新增", 3, "变化", 3, "最近", 1)));

        rules.add(new Rule("VENUE", "统计各场地的承接量与座位数",
                "bar", "场地承接讲座数 Top %d",
                cues("场地", 5, "教室", 4, "报告厅", 4, "楼栋", 4, "座位数", 3, "厅", 2)));

        rules.add(new Rule("ORGANIZER", "统计各主办方发布的讲座数量",
                "bar", "主办方发布讲座数 Top %d",
                cues("主办方", 5, "发布讲座", 5, "谁发布", 4, "各部门", 3, "老师发布", 4)));

        rules.add(new Rule("OVERVIEW", "给出全站核心指标总览",
                "table", "全站数据总览",
                cues("总览", 4, "概况", 4, "整体", 3, "全站", 3, "总共", 3,
                        "一共有多少", 4, "多少场讲座", 3, "平台数据", 4)));

        return List.copyOf(rules);
    }

    /** 小工具：把 "词, 权重, 词, 权重..." 变成有序 Map */
    private static Map<String, Integer> cues(Object... kv) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put((String) kv[i], (Integer) kv[i + 1]);
        }
        return m;
    }

    /**
     * 一条规则。
     *
     * @param id     模板标识
     * @param intent 中文意图（回给前端展示"我是怎么理解的"）
     * @param chart  建议图表类型
     * @param title  图表标题模板（%d 为 topN、%2$d 为 days）
     * @param cues   同义词 → 权重
     */
    private record Rule(String id, String intent, String chart, String title, Map<String, Integer> cues) {
    }
}
