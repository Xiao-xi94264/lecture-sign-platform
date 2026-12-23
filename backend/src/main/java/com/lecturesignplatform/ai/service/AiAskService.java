package com.lecturesignplatform.ai.service;

import com.lecturesignplatform.ai.vo.AskAnswerVO;
import com.lecturesignplatform.ai.llm.LlmSqlClient;
import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 智能问数编排：解析 → 生成 → 守卫 → 执行 → 解释。
 *
 * <p>这个类只做"串起来"和"说话"，每个环节都在自己的类里：</p>
 * <pre>
 *   问题 ──► RuleIntentEngine / LlmSqlClient  ──► CanonicalQuery
 *                                                     │
 *                                                     ▼
 *                                                 SqlGuard（不通过就拒绝）
 *                                                     │
 *                                                     ▼
 *                                                 SqlRunner（8s 超时、200 行上限）
 *                                                     │
 *                                                     ▼
 *                                          结论生成 + 图表建议 ──► AskAnswerVO
 * </pre>
 *
 * <p>两个设计取向值得写进报告：</p>
 * <ol>
 *   <li><b>不做"直接回一段自然语言"</b>：那是最容易被质疑的形态（数字从哪来的没人知道）。
 *       这里永远把 SQL 和逐行结果一起返回，自然语言只是对结果的复述。</li>
 *   <li><b>失败要说得清楚</b>：没听懂就返回"不支持 + 示例问题"，SQL 被守卫拦下就返回
 *       拦截原因，绝不静默返回一个空表让用户以为"真的没数据"。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiAskService {

    private final RuleIntentEngine ruleEngine;
    private final SqlGuard sqlGuard;
    private final SqlRunner sqlRunner;
    /** 大模型客户端是可选 Bean：没配 key 时容器里没有它，这里就是空的 */
    private final ObjectProvider<LlmSqlClient> llmProvider;

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public AskAnswerVO ask(String question) {
        long t0 = System.currentTimeMillis();
        String q = question == null ? "" : question.strip();
        if (q.isEmpty()) {
            throw new BizException(ResultCode.AI_QUESTION_UNSUPPORTED, "请输入要查询的问题");
        }

        // ---------- 0. 写意图前置拦截 ----------
        // 放在解析之前，是因为"帮我改学生的密码"这类问题能被词表误判成合法的只读查询，
        // 答得出来但答非所问。宁可明确拒绝，也不要给一个看起来对的结果。
        if (RuleIntentEngine.hasWriteIntent(q)) {
            throw new BizException(ResultCode.AI_SQL_REJECTED,
                    "智能问数只开放只读查询，不能修改、删除或导出数据。请换成统计类问题，例如「报名状态分布」");
        }

        // ---------- 1. 解析 ----------
        Optional<CanonicalQuery> parsed;
        String engine;
        LlmSqlClient llm = llmProvider.getIfAvailable();
        if (llm != null && llm.enabled()) {
            parsed = llm.translate(q);
            engine = "LLM";
            if (parsed.isEmpty()) {
                // 大模型没给出可用 SQL 时退回规则引擎，宁可答得朴素也不要答不出来
                parsed = ruleEngine.parse(q);
                engine = parsed.isPresent() ? "RULE(LLM 回退)" : "LLM";
            }
        } else {
            parsed = ruleEngine.parse(q);
            engine = "RULE";
        }

        if (parsed.isEmpty()) {
            throw new BizException(ResultCode.AI_QUESTION_UNSUPPORTED,
                    "没听懂这个问题。可以问：" + String.join("；", SemanticCatalog.SAMPLE_QUESTIONS.subList(0, 4)));
        }
        CanonicalQuery cq = parsed.get();

        // ---------- 2. 守卫 ----------
        SqlGuard.Report report = sqlGuard.check(cq.sql());
        if (!report.passed()) {
            log.warn("NL2SQL 被守卫拦下：{} | SQL={}", report.notes(), cq.sql());
            throw new BizException(ResultCode.AI_SQL_REJECTED, "生成的 SQL 未通过安全校验：" + report.notes());
        }

        // ---------- 3. 执行 ----------
        List<Map<String, Object>> rows = sqlRunner.run(report.sql());

        // ---------- 4. 组装 ----------
        AskAnswerVO vo = new AskAnswerVO();
        vo.setQuestion(q);
        vo.setEngine(engine);
        vo.setTemplateId(cq.templateId());
        vo.setIntent(cq.intent());
        vo.setMatchedKeywords(cq.keywords());
        vo.setSql(report.sql());
        vo.setSqlArgs(cq.args());
        vo.setGuardPassed(true);
        vo.setGuardNotes(report.notes());
        vo.setRows(rows);
        vo.setRowCount(rows.size());
        vo.setChartType(cq.chartType());
        vo.setChartTitle(cq.chartTitle());
        String[] axis = chartFields(cq.templateId());
        if (axis != null) {
            vo.setChartX(axis[0]);
            vo.setChartY(axis[1]);
        }

        List<String> columns = rows.isEmpty()
                ? List.of()
                : new ArrayList<>(rows.get(0).keySet());
        vo.setColumns(columns);

        vo.setExplanation(buildExplanation(cq, rows));
        vo.setInsights(buildInsights(cq.templateId(), rows));

        vo.setElapsedMs(System.currentTimeMillis() - t0);
        vo.setGeneratedAt(LocalDateTime.now().format(TS));

        if (rows.size() > SqlGuard.MAX_ROWS) {
            vo.setInsights(append(vo.getInsights(), "结果超过 " + SqlGuard.MAX_ROWS + " 行，已截断显示"));
        }
        return vo;
    }

    // ==================================================================
    // 自然语言结论
    // ==================================================================

    private String buildExplanation(CanonicalQuery cq, List<Map<String, Object>> rows) {
        String head = "已理解你的问题为「" + cq.intent() + "」，";
        if (rows.isEmpty()) {
            return head + "查询执行成功，但没有匹配到数据（多数情况下说明该范围本身为空，而不是出错）。";
        }
        return switch (cq.templateId()) {
            case "OVERSOLD" -> {
                long n = (long) num(first(rows), "超卖讲座数");
                yield n == 0
                        ? head + "共 0 场讲座出现报名人数超过容量，说明行锁 + 库存校验在并发下是有效的。"
                        : head + "发现 " + n + " 场讲座报名人数超过容量，需要检查并发控制。";
            }
            case "SCORE" -> head + "按分数分档统计，共 " + sum(rows, "数量")
                    + " 条有效评价，最低分 " + rows.get(rows.size() - 1).get("分数")
                    + " 分、最高分 " + first(rows).get("分数") + " 分。";
            default -> head + "已生成并执行 1 条只读 SQL，返回 " + rows.size()
                    + " 行结果，明细见下方表格与图表。";
        };
    }

    // ==================================================================
    // 数据洞察：从结果里挑出"最值得说的一句"
    // ==================================================================

    private List<String> buildInsights(String templateId, List<Map<String, Object>> rows) {
        List<String> out = new ArrayList<>();
        if (rows.isEmpty()) {
            return out;
        }
        switch (templateId) {
            case "OVERVIEW" -> {
                Map<String, Object> r = first(rows);
                out.add("全站 " + fmt(r.get("讲座总数")) + " 场讲座，有效报名 " + fmt(r.get("有效报名"))
                        + " 条，签到记录 " + fmt(r.get("签到记录")) + " 条");
                out.add("评价 " + fmt(r.get("评价总数")) + " 条，平均评分 " + fmt(r.get("平均评分")) + " 分（满分 5 分）");
            }
            case "STATUS_DIST" -> {
                long total = sum(rows, "数量");
                Map<String, Object> top = maxBy(rows, "数量");
                out.add("占比最高的状态是「" + top.get("中文名") + "」，" + fmt(top.get("数量"))
                        + " 条，占 " + pct((long) num(top, "数量"), total));
                long attended = rows.stream()
                        .filter(r -> List.of("CHECKED_IN", "ATTENDED", "EVALUATED").contains(String.valueOf(r.get("状态"))))
                        .mapToLong(r -> (long) num(r, "数量")).sum();
                out.add("真正到场（已签到/已听讲/已评价）合计 " + attended + " 条，占全量 " + pct(attended, total));
            }
            case "TOP_LECTURES" -> {
                Map<String, Object> r = first(rows);
                out.add("报名最多的是《" + r.get("讲座") + "》，" + fmt(r.get("报名人数"))
                        + " 人报名，容量 " + fmt(r.get("容量")) + "，报名率 " + fmt(r.get("报名率%")) + "%");
            }
            case "TREND" -> {
                long total = sum(rows, "新增报名");
                Map<String, Object> peak = maxBy(rows, "新增报名");
                out.add("统计区间内累计新增报名 " + total + " 条，峰值出现在 " + peak.get("日期")
                        + "，当天 " + fmt(peak.get("新增报名")) + " 条");
                out.add("区间共 " + rows.size() + " 天有报名记录，日均 "
                        + (rows.isEmpty() ? 0 : total / rows.size()) + " 条");
            }
            case "ATTENDANCE" -> {
                Map<String, Object> best = first(rows);
                out.add("排在第一的是《" + best.get("讲座") + "》，应到 " + fmt(best.get("应到"))
                        + " 人、到场 " + fmt(best.get("到场")) + " 人，出勤率 " + fmt(best.get("出勤率%")) + "%");
                out.add("提示：出勤率的分母包含未到场（NO_SHOW），否则所有讲座都会是 100%");
            }
            case "WAITLIST" -> {
                Map<String, Object> r = first(rows);
                out.add("候补最长的是《" + r.get("讲座") + "》，" + fmt(r.get("候补人数"))
                        + " 人在排队，容量 " + fmt(r.get("容量")) + "，说明该场需求远超供给");
            }
            case "SCORE" -> {
                double totalCnt = sum(rows, "数量");
                double weighted = rows.stream().mapToDouble(r -> num(r, "分数") * num(r, "数量")).sum();
                out.add("加权平均分 " + String.format("%.2f", weighted / Math.max(totalCnt, 1))
                        + " 分，4 分及以上合计 " + pct(rows.stream()
                        .filter(r -> num(r, "分数") >= 4).mapToLong(r -> (long) num(r, "数量")).sum(), (long) totalCnt));
            }
            case "VENUE" -> {
                Map<String, Object> r = first(rows);
                out.add("承接讲座最多的是「" + r.get("场地") + "」，" + fmt(r.get("承接讲座数"))
                        + " 场，座位 " + fmt(r.get("座位数")) + " 个");
            }
            case "USER_TOP" -> {
                Map<String, Object> r = first(rows);
                out.add("最活跃的是 " + r.get("学号") + "（" + r.get("姓名") + "），"
                        + fmt(r.get("参与场次")) + " 场里到场 " + fmt(r.get("到场次数")) + " 次");
            }
            case "OVERSOLD" -> {
                long n = (long) num(first(rows), "超卖讲座数");
                out.add(n == 0 ? "0 场超卖 —— 与并发压测结论一致（20 并发抢 5 个名额，最终只有 5 条成功）"
                        : "有 " + n + " 场超卖，需要排查库存扣减是否在事务内完成");
            }
            case "ORGANIZER" -> {
                Map<String, Object> r = first(rows);
                out.add("发布最多的是 " + r.get("主办方") + "（" + r.get("姓名") + "），"
                        + fmt(r.get("发布讲座数")) + " 场，平均容量 " + fmt(r.get("平均容量")) + " 人");
            }
            default -> {
            }
        }
        return out;
    }

    // ==================================================================
    // 小工具
    // ==================================================================

    /**
     * 每个模板的图表轴字段。
     *
     * <p>为什么不让前端"自己找第一个数值列"：像"报名最多的讲座"这种结果，
     * 列里有容量、报名人数、报名率三个数值，猜第一个会画成"容量排行"，
     * 图看着挺正常但结论是错的。模板知道自己的语义，就由模板给出轴，
     * 前端只负责画——这叫"可视化契约"，也避免各页面各猜一套。</p>
     */
    private String[] chartFields(String templateId) {
        return switch (templateId) {
            case "STATUS_DIST" -> new String[]{"中文名", "数量"};
            case "TOP_LECTURES" -> new String[]{"讲座", "报名人数"};
            case "TREND" -> new String[]{"日期", "新增报名"};
            case "ATTENDANCE" -> new String[]{"讲座", "出勤率%"};
            case "WAITLIST" -> new String[]{"讲座", "候补人数"};
            case "SCORE" -> new String[]{"分数", "数量"};
            case "VENUE" -> new String[]{"场地", "承接讲座数"};
            case "USER_TOP" -> new String[]{"学号", "参与场次"};
            case "ORGANIZER" -> new String[]{"主办方", "发布讲座数"};
            default -> null;
        };
    }

    private Map<String, Object> first(List<Map<String, Object>> rows) {
        return rows.get(0);
    }

    private Map<String, Object> maxBy(List<Map<String, Object>> rows, String key) {
        Map<String, Object> best = rows.get(0);
        for (Map<String, Object> r : rows) {
            if (num(r, key) > num(best, key)) {
                best = r;
            }
        }
        return best;
    }

    /** 结果里 COUNT 是 Long、ROUND 是 BigDecimal、SUM(Boolean) 也可能是 BigDecimal，统一转 double */
    private double num(Map<String, Object> row, String key) {
        Object v = row.get(key);
        if (v == null) {
            return 0;
        }
        if (v instanceof BigDecimal b) {
            return b.doubleValue();
        }
        if (v instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return Double.parseDouble(String.valueOf(v));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private long sum(List<Map<String, Object>> rows, String key) {
        return (long) rows.stream().mapToDouble(r -> num(r, key)).sum();
    }

    private String fmt(Object v) {
        if (v == null) {
            return "-";
        }
        if (v instanceof BigDecimal b) {
            return b.stripTrailingZeros().toPlainString();
        }
        if (v instanceof Number n) {
            double d = n.doubleValue();
            if (d == Math.floor(d) && !Double.isInfinite(d)) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        }
        return String.valueOf(v);
    }

    private String pct(long part, long total) {
        if (total <= 0) {
            return "0%";
        }
        return String.format("%.2f%%", part * 100.0 / total);
    }

    private List<String> append(List<String> list, String item) {
        List<String> copy = new ArrayList<>(list);
        copy.add(item);
        return copy;
    }

    /** 供前端展示示例问题 */
    public Map<String, Object> capabilities() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("samples", SemanticCatalog.SAMPLE_QUESTIONS);
        LlmSqlClient llm = llmProvider.getIfAvailable();
        m.put("engine", llm != null && llm.enabled() ? "LLM" : "RULE");
        m.put("maxRows", SqlGuard.MAX_ROWS);
        m.put("allowedTables", SemanticCatalog.ALLOWED_TABLES);
        return m;
    }
}
