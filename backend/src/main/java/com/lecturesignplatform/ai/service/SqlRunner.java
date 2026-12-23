package com.lecturesignplatform.ai.service;

import com.lecturesignplatform.common.exception.BizException;
import com.lecturesignplatform.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.util.List;
import java.util.Map;

/**
 * SQL 执行器：只负责"把过了守卫的 SQL 跑出来"，别的什么都不做。
 *
 * <p>三个刻意的限制：</p>
 * <ul>
 *   <li><b>独立 JdbcTemplate</b>：不复用业务那个，避免把 8 秒超时传染给正常接口。
 *       这里自己建一个，只设置超时与最大行数。</li>
 *   <li><b>queryTimeout = 8s</b>：百万级表上一条写歪的聚合能跑几分钟，卡住连接池
 *       等于拖垮全站。超时直接报错，比"转圈等到用户放弃"好。</li>
 *   <li><b>maxRows = 201</b>：多取一行用来判断"是否被截断"，回给前端时可以提示
 *       "结果已截断"。这是守卫里 LIMIT 200 的第二道保险。</li>
 * </ul>
 */
@Slf4j
@Component
public class SqlRunner {

    /**
     * 15 秒：百万级表上"对近一年讲座做一次分组"这种查询实测 6~10 秒，
     * 卡太紧会把正常问题误杀；再长就等于让一条查询占死连接，宁可报错让用户缩范围。
     */
    private static final int TIMEOUT_SECONDS = 15;

    private final JdbcTemplate readOnlyJdbc;

    public SqlRunner(JdbcTemplate jdbcTemplate) {
        DataSource ds = jdbcTemplate.getDataSource();
        JdbcTemplate t = new JdbcTemplate(ds);
        t.setQueryTimeout(TIMEOUT_SECONDS);
        t.setMaxRows(SqlGuard.MAX_ROWS + 1);
        this.readOnlyJdbc = t;
    }

    /**
     * 执行只读查询。
     *
     * @param sql 已经过 {@link SqlGuard} 校验并规范化的 SQL
     * @return 结果行；列名即 SQL 里的别名（本项目统一用中文别名）
     */
    public List<Map<String, Object>> run(String sql) {
        long t0 = System.currentTimeMillis();
        try {
            List<Map<String, Object>> rows = readOnlyJdbc.queryForList(sql);
            long cost = System.currentTimeMillis() - t0;
            log.info("NL2SQL 执行完成：{} 行，{} ms", rows.size(), cost);
            return rows;
        } catch (DataAccessException e) {
            String msg = String.valueOf(e.getMostSpecificCause().getMessage());
            log.warn("NL2SQL 执行失败：{} | SQL={}", msg, sql);
            if (msg.toLowerCase().contains("timeout") || msg.toLowerCase().contains("interrupted")) {
                throw new BizException(ResultCode.AI_QUERY_TIMEOUT, "查询超过 " + TIMEOUT_SECONDS + " 秒，请缩短时间范围");
            }
            throw new BizException(ResultCode.AI_QUERY_FAILED, "查询执行失败：" + msg);
        }
    }
}
