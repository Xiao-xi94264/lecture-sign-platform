package com.lecturesignplatform.ai.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lecturesignplatform.ai.service.CanonicalQuery;
import com.lecturesignplatform.ai.service.SemanticCatalog;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 可选的大模型 SQL 生成器（OpenAI 兼容协议，DeepSeek / 通义 / 本地 vLLM 都能接）。
 *
 * <p><b>为什么做成条件装配</b>：答辩机房的网络和 API key 都不归我们控制。
 * 只有 {@code ai.llm.enabled=true} 且配置了 base-url、api-key 时这个 Bean 才会被注册，
 * 否则容器里根本没有它，{@link com.lecturesignplatform.ai.service.AiAskService} 直接走规则引擎。
 * 这样"配了 key 用模型、没配也一定能演示"，不会出现现场 404 的尴尬。</p>
 *
 * <p><b>为什么模型输出不算数</b>：模型只负责把问题翻译成 SQL 文本，
 * 它产出的 SQL 同样要过 {@link com.lecturesignplatform.ai.service.SqlGuard}。
 * "相信模型"在数据库场景下是不成立的——它会因为训练数据里的习惯写出
 * {@code delete from ...} 或者漏掉 {@code deleted = 0}，所以这一层只当"翻译官"，
 * 不当"执行者"。</p>
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "ai.llm.enabled", havingValue = "true")
public class LlmSqlClient {

    private final RestClient client;
    private final ObjectMapper mapper = new ObjectMapper();
    private final String model;

    public LlmSqlClient(@Value("${ai.llm.base-url}") String baseUrl,
                        @Value("${ai.llm.api-key}") String apiKey,
                        @Value("${ai.llm.model:deepseek-chat}") String model) {
        this.model = model;
        this.client = RestClient.builder()
                .baseUrl(baseUrl)
                .defaultHeader("Authorization", "Bearer " + apiKey)
                .defaultHeader("Content-Type", "application/json")
                .build();
        log.info("NL2SQL 大模型引擎已启用：model={}", model);
    }

    public boolean enabled() {
        return true;
    }

    /**
     * 把自然语言翻成 SQL。
     *
     * <p>任何异常都返回 {@link Optional#empty()}，交给上层回退到规则引擎 ——
     * 大模型超时不该让整个问数功能不可用。</p>
     */
    public Optional<CanonicalQuery> translate(String question) {
        try {
            String systemPrompt = SemanticCatalog.SCHEMA_PROMPT
                    + "\n\n== 参考示例 ==\n" + String.join("\n\n", SemanticCatalog.FEW_SHOTS);

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", model);
            body.put("temperature", 0);
            body.put("max_tokens", 600);
            body.put("messages", List.of(
                    Map.of("role", "system", "content", systemPrompt),
                    Map.of("role", "user", "content", question)));

            String raw = client.post()
                    .uri("/chat/completions")
                    .body(body)
                    .retrieve()
                    .body(String.class);

            JsonNode root = mapper.readTree(raw);
            String sql = root.path("choices").path(0).path("message").path("content").asText("").strip();
            sql = cleanSql(sql);
            if (sql.isEmpty()) {
                return Optional.empty();
            }
            log.info("大模型生成 SQL：{}", sql);
            return Optional.of(new CanonicalQuery(
                    "LLM", "由大模型理解的自然语言查询", sql, List.of(),
                    "table", "大模型生成的查询", List.of()));
        } catch (Exception e) {
            log.warn("大模型生成失败，回退规则引擎：{}", e.getMessage());
            return Optional.empty();
        }
    }

    /** 模型爱把 SQL 包在 ```sql 里，还会带分号，这里剥掉 */
    private String cleanSql(String s) {
        String out = s.strip();
        if (out.startsWith("```")) {
            int firstNl = out.indexOf('\n');
            if (firstNl > 0) {
                out = out.substring(firstNl + 1);
            }
            int fence = out.lastIndexOf("```");
            if (fence >= 0) {
                out = out.substring(0, fence);
            }
        }
        out = out.strip();
        while (out.endsWith(";")) {
            out = out.substring(0, out.length() - 1).strip();
        }
        // 只认第一条 SELECT：模型偶尔会多吐解释文字
        int idx = out.toLowerCase().indexOf("select");
        return idx > 0 ? out.substring(idx).strip() : out;
    }
}
