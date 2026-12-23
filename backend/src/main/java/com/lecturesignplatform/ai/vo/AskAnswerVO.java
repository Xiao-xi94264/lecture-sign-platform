package com.lecturesignplatform.ai.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * NL2SQL 回答。
 *
 * <p>返回体刻意做成"全过程可审计"：不仅给结果，还把意图识别、命中的关键词、
 * 最终执行的 SQL、安全校验的每一条结论、耗时都摆出来。答辩现场老师最常问的两句话是
 * "你凭什么觉得它没乱查数据"和"它真查的是数据库还是写死的"——这个结构就是答案，
 * 点开任何一次提问都能倒查到底层 SQL 与执行耗时。</p>
 */
@Data
public class AskAnswerVO {

    /** 原始问题 */
    private String question;

    /** 生成引擎：RULE（本地规则，离线可跑）/ LLM（大模型生成后经同一套守卫） */
    private String engine;

    /** 命中的查询模板标识，如 TOP_LECTURES */
    private String templateId;

    /** 中文意图描述，如"按报名量给讲座排名" */
    private String intent;

    /** 命中的关键词，便于解释"为什么理解成这个意思" */
    private List<String> matchedKeywords = new ArrayList<>();

    /** 最终执行的 SQL（含参数占位符 ?） */
    private String sql;

    /** 与 SQL 中 ? 一一对应的参数值 */
    private List<Object> sqlArgs = new ArrayList<>();

    /** 安全校验是否通过 */
    private boolean guardPassed;

    /** 安全校验逐条结论 */
    private List<String> guardNotes = new ArrayList<>();

    /** 结果列标题（中文） */
    private List<String> columns = new ArrayList<>();

    /** 结果行 */
    private List<Map<String, Object>> rows = new ArrayList<>();

    /** 结果行数 */
    private int rowCount;

    /** 执行耗时（毫秒），含解析 + 校验 + 查询 */
    private long elapsedMs;

    /** 图表建议：table / bar / line / pie */
    private String chartType;

    /** 图表 X 轴字段（列名），由模板给出而不是前端猜 */
    private String chartX;

    /** 图表 Y 轴字段（列名） */
    private String chartY;

    /** 图表标题 */
    private String chartTitle;

    /** 自然语言结论 */
    private String explanation;

    /** 从结果里直接算出来的洞察，避免"只给表不说话" */
    private List<String> insights = new ArrayList<>();

    /** 生成时间 */
    private String generatedAt;
}
