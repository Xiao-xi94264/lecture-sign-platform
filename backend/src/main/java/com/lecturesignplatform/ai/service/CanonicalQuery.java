package com.lecturesignplatform.ai.service;

import java.util.List;

/**
 * 一次"规范查询"：意图定下来之后、交给守卫之前的样子。
 *
 * <p>为什么要有这层中间结构，而不是直接拼字符串：意图解析、SQL 生成、安全校验、
 * 执行、画图是五个可以独立替换的步骤。规则引擎和未来的大模型引擎都产出
 * {@code CanonicalQuery}，后面的守卫和执行完全不关心 SQL 是谁写的——这是"可插拔"
 * 的落点，也是我在文档里说"换模型不用改安全层"的依据。</p>
 *
 * @param templateId 模板标识
 * @param intent     中文意图
 * @param sql        带 ? 占位符的 SQL
 * @param args       占位符参数
 * @param chartType  table / bar / line / pie
 * @param chartTitle 图表标题
 * @param keywords   命中的关键词
 */
public record CanonicalQuery(
        String templateId,
        String intent,
        String sql,
        List<Object> args,
        String chartType,
        String chartTitle,
        List<String> keywords) {
}
