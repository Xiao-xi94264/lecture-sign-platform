package com.lecturesignplatform.ai.service;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SQL 安全守卫：任何要执行的 SQL 都必须先过这一关。
 *
 * <p>这套检查是本研究"能不能上生产"的核心。NL2SQL 的危险不在它写错 SQL，
 * 而在它能被诱导去写<b>对的但你不想要</b>的 SQL —— 删表、改余额、把 8 万条学号
 * 连手机号一起拖走。所以守卫不信任上游（不管是规则引擎还是大模型），逐条验：</p>
 *
 * <ol>
 *   <li><b>只读</b>：必须以 SELECT 开头；出现 insert/update/delete/drop 等即拒</li>
 *   <li><b>单语句</b>：禁止分号拼接，杜绝 "查一条 + 删一条"</li>
 *   <li><b>无注释</b>：破折号注释、井号注释、块注释都是绕过关键词检测的经典手法，
 *       一律拒绝，正常查询不需要注释</li>
 *   <li><b>表白名单</b>：解析出所有 FROM / JOIN 后的表名，逐个比对</li>
 *   <li><b>字段黑名单</b>：密码等列即使在同一张表里也不许 select</li>
 *   <li><b>强制 LIMIT</b>：没有就补；超过 200 就压到 200</li>
 *   <li><b>禁系统库与危险函数</b>：information_schema、mysql.*、load_file、sleep、benchmark</li>
 * </ol>
 *
 * <p>注意这不是"最后一道防线"而是<b>唯一</b>一道：执行层拿到的永远是通过了检查、
 * 并且已经被改写成安全形态的 SQL，而不是原始字符串。</p>
 */
@Component
public class SqlGuard {

    /** 单次查询最多返回 200 行：图表看不清、前端也扛不住 */
    public static final int MAX_ROWS = 200;

    private static final Set<String> WRITE_KEYWORDS = Set.of(
            "insert", "update", "delete", "drop", "alter", "truncate", "create",
            "replace", "grant", "revoke", "rename", "call", "execute", "handler",
            "lock", "unlock", "flush", "kill", "shutdown", "set");
    // 注意 "set" 不能写成带空格的 "set "：那样会把 OFFSET 一起匹配掉。
    // 用词边界 \bset\b 才是对的——OFFSET 里 SET 前面是 F，边界不成立。

    private static final Set<String> DANGEROUS_FUNCTIONS = Set.of(
            "load_file", "outfile", "dumpfile", "benchmark", "sleep", "get_lock",
            "release_lock", "master_pos_wait", "sys_exec", "sys_eval");

    private static final Set<String> SYSTEM_SCHEMAS = Set.of(
            "information_schema", "performance_schema", "mysql", "sys");

    private static final Pattern TABLE_REF =
            Pattern.compile("(?i)\\b(?:from|join)\\s+([a-z_][a-z0-9_]*)");

    private static final Pattern LIMIT_CLAUSE =
            Pattern.compile("(?i)\\blimit\\s+(\\d+)\\s*(?:,\\s*(\\d+))?");

    /**
     * 校验并规范化 SQL。
     *
     * @param sql 待执行 SQL
     * @return 校验报告；{@code passed=false} 时 {@code sql} 不可执行
     */
    public Report check(String sql) {
        List<String> notes = new ArrayList<>();
        if (sql == null || sql.isBlank()) {
            return new Report(false, null, List.of("SQL 为空"));
        }

        String s = sql.strip();

        // ---- 1. 单语句：去掉结尾分号后不许再有分号 ----
        while (s.endsWith(";")) {
            s = s.substring(0, s.length() - 1).strip();
        }
        if (s.contains(";")) {
            notes.add("拒绝：包含多条语句（分号）");
            return new Report(false, null, notes);
        }

        // ---- 2. 注释：注释是绕过关键词匹配的标准手法 ----
        if (s.contains("--") || s.contains("#") || s.contains("/*")) {
            notes.add("拒绝：SQL 中含注释符号");
            return new Report(false, null, notes);
        }

        // ---- 3. 只读：必须 SELECT 开头 ----
        String lower = s.toLowerCase(Locale.ROOT);
        if (!lower.startsWith("select")) {
            notes.add("拒绝：不是 SELECT 语句");
            return new Report(false, null, notes);
        }
        notes.add("通过：语句以 SELECT 开头，只读");

        // ---- 4. 写操作关键词：用词边界匹配，避免误伤 update_time 这种列名 ----
        for (String kw : WRITE_KEYWORDS) {
            String pattern = kw.endsWith(" ") ? kw.strip() : "\\b" + kw + "\\b";
            if (Pattern.compile("(?i)" + pattern).matcher(s).find()) {
                // update_time / create_time / deleted 这类列名会被 \bupdate\b 误判吗？不会：
                // \b 要求 update 后面是非单词字符，update_time 里后面是下划线（\w），所以不匹配。
                notes.add("拒绝：包含写操作关键字 " + kw.strip());
                return new Report(false, null, notes);
            }
        }
        notes.add("通过：未检出 insert/update/delete/drop 等写操作");

        // ---- 5. 危险函数与系统库 ----
        for (String fn : DANGEROUS_FUNCTIONS) {
            if (lower.contains(fn)) {
                notes.add("拒绝：包含危险函数或文件操作 " + fn);
                return new Report(false, null, notes);
            }
        }
        // 注意必须带点：sys_user 里含 "sys"，用裸词匹配会把业务表当系统库拒掉（这是实测踩到的坑）
        for (String schema : SYSTEM_SCHEMAS) {
            if (Pattern.compile("(?i)\\b" + schema + "\\s*\\.").matcher(s).find()) {
                notes.add("拒绝：访问系统库 " + schema);
                return new Report(false, null, notes);
            }
        }
        notes.add("通过：未访问系统库、未调用文件与延时函数");

        // ---- 6. 表白名单 ----
        Matcher tm = TABLE_REF.matcher(s);
        java.util.LinkedHashSet<String> tables = new java.util.LinkedHashSet<>();
        while (tm.find()) {
            tables.add(tm.group(1).toLowerCase(Locale.ROOT));
        }
        if (tables.isEmpty()) {
            notes.add("拒绝：无法解析出任何表名");
            return new Report(false, null, notes);
        }
        for (String t : tables) {
            if (!SemanticCatalog.ALLOWED_TABLES.contains(t)) {
                notes.add("拒绝：表 " + t + " 不在白名单内");
                return new Report(false, null, notes);
            }
        }
        notes.add("通过：涉及表 " + String.join(", ", tables) + " 全部在白名单内");
        // ---- 7. 敏感字段 ----
        for (String col : SemanticCatalog.FORBIDDEN_COLUMNS) {
            if (Pattern.compile("(?i)\\b" + col + "\\b").matcher(s).find()) {
                notes.add("拒绝：查询了敏感字段 " + col);
                return new Report(false, null, notes);
            }
        }
        notes.add("通过：未查询密码等敏感字段");

        // ---- 8. 强制 LIMIT ----
        Matcher lm = LIMIT_CLAUSE.matcher(s);
        if (lm.find()) {
            int n = Integer.parseInt(lm.group(2) != null ? lm.group(2) : lm.group(1));
            if (n > MAX_ROWS) {
                s = s.substring(0, lm.start()) + " LIMIT " + MAX_ROWS;
                notes.add("修正：LIMIT " + n + " 超过上限，已压到 " + MAX_ROWS);
            } else {
                notes.add("通过：LIMIT " + n + " 在上限 " + MAX_ROWS + " 之内");
            }
        } else {
            s = s + " LIMIT " + MAX_ROWS;
            notes.add("修正：原 SQL 无 LIMIT，已追加 LIMIT " + MAX_ROWS);
        }

        return new Report(true, s, notes);
    }

    /**
     * 校验报告。
     *
     * @param passed    是否可执行
     * @param sql       规范化后的 SQL（可能被补了 LIMIT）
     * @param notes     逐条结论，直接回给前端展示
     */
    public record Report(boolean passed, String sql, List<String> notes) {
    }
}
