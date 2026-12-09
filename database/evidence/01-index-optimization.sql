-- ============================================================
-- 01 索引设计与 SQL 优化 —— 证据采集脚本（owner: zjx）
-- ============================================================
-- 用法（Windows / Git Bash，MySQL 客户端在 D:\App-Dowload\MySql\mysql-9.7.1-winx64\bin）：
--   mysql -h 127.0.0.1 -u lsp --database=LectureSignPlatform -N -r < 01-index-optimization.sql
-- 把输出重定向到 txt 即为原始证据：
--   ... -N -r < 01-index-optimization.sql > 01-index-optimization-result.txt
--
-- 为什么用 EXPLAIN ANALYZE 而不是只看 EXPLAIN：
--   EXPLAIN 给的是**估算**（rows / cost 都是猜的），答辩时容易被问
--   "你怎么证明真的快"。ANALYZE 会真实执行并给出 actual time / actual rows，
--   是唯一能排除优化器估算偏差的证据。
--
-- 为什么"优化前"用 IGNORE INDEX 而不是删索引：
--   同一份数据、同一时刻、同一个连接参数下对比，才排除变量干扰。
--   删了索引再建回去，两次测量之间缓冲池状态已经不同，数据不可比。
--
-- 基准数据：registration 500,015 行 / login_log 400,010 行 / sys_user 50,010 行
--          lecture 2,002 行 / checkin_record 80,008 行
-- ============================================================

-- ------------------------------------------------------------
-- 场景 1：学生查「我的报名」（GET /registrations/mine）
--   真实 SQL：WHERE user_id=? AND status IN (...) ORDER BY applied_at DESC
--   期望索引：idx_user_status_applied (user_id, status, applied_at)
-- ------------------------------------------------------------
SELECT '===== 场景 1：我的报名（500,015 行中找 2 行）=====' AS msg;
SELECT '----- 优化前：IGNORE 全部索引，强制全表扫描 -----' AS msg;
EXPLAIN ANALYZE
SELECT id, lecture_id, status, applied_at
FROM registration
IGNORE INDEX (idx_user_status_applied, idx_status_applied, idx_lecture_status_queue,
              uk_lecture_user, idx_applied_at, idx_lecture_applied)
WHERE user_id = 1003 AND status IN ('REGISTERED', 'WAITLISTED')
ORDER BY applied_at DESC LIMIT 20;

SELECT '----- 优化后：命中 idx_user_status_applied -----' AS msg;
EXPLAIN ANALYZE
SELECT id, lecture_id, status, applied_at
FROM registration
WHERE user_id = 1003 AND status IN ('REGISTERED', 'WAITLISTED')
ORDER BY applied_at DESC LIMIT 20;

-- ------------------------------------------------------------
-- 场景 2：候补队首（报名域转正时要取队首）
--   真实 SQL：WHERE lecture_id=? AND status='WAITLISTED' ORDER BY queue_no LIMIT 1
--   期望索引：idx_lecture_status_queue (lecture_id, status, queue_no)
--   考点：三列顺序必须与「等值 + 等值 + 排序」完全一致，否则仍会 filesort
-- ------------------------------------------------------------
SELECT '===== 场景 2：候补队首 =====' AS msg;
SELECT '----- 优化前：强制全表 -----' AS msg;
EXPLAIN ANALYZE
SELECT id, user_id, queue_no
FROM registration
IGNORE INDEX (idx_user_status_applied, idx_status_applied, idx_lecture_status_queue,
              uk_lecture_user, idx_applied_at, idx_lecture_applied)
WHERE lecture_id = 1000001 AND status = 'WAITLISTED'
ORDER BY queue_no LIMIT 1;

SELECT '----- 优化后：命中 idx_lecture_status_queue -----' AS msg;
EXPLAIN ANALYZE
SELECT id, user_id, queue_no
FROM registration
WHERE lecture_id = 1000001 AND status = 'WAITLISTED'
ORDER BY queue_no LIMIT 1;

-- ------------------------------------------------------------
-- 场景 3：讲座列表按分类筛选（P1 新增业务）
--   真实 SQL：WHERE category_id=? AND status=? ORDER BY start_time DESC
--   实测落点：idx_category（category_id=2104 命中 338 行），再回表过滤 status 并排序。
--   考点：另一个候选 idx_status_start 能给出 1,796 行有序结果，但合并两个 334/338 行的
--         候选索引后，优化器选了**行数更少**的 idx_category —— 说明索引选择看的是
--         成本估算（扇出 × 回表代价），不是"有索引就一定用排序那个"。
--         category_id 只有 6 个取值，单列索引选择性很低，但配合 status 过滤已足够；
--         若数据量再涨一个量级，正确做法是 (status, category_id, start_time) 联合索引，
--         而不是再堆一个单列索引。当前 2,002 行的表不值得为 0.1ms 的差异加索引。
-- ------------------------------------------------------------
SELECT '===== 场景 3：讲座列表按分类筛选 =====' AS msg;
SELECT '----- 优化前：强制全表 -----' AS msg;
EXPLAIN ANALYZE
SELECT id, title, start_time
FROM lecture
IGNORE INDEX (idx_status_start, idx_category, idx_start_time, idx_organizer, idx_sign_code)
WHERE category_id = 2104 AND status = 4
ORDER BY start_time DESC LIMIT 20;

SELECT '----- 优化后：优化器选 idx_category（338 行），回表过滤 status -----' AS msg;
EXPLAIN ANALYZE
SELECT id, title, start_time
FROM lecture
WHERE category_id = 2104 AND status = 4
ORDER BY start_time DESC LIMIT 20;

-- ------------------------------------------------------------
-- 场景 4：单讲座的报名列表（主办方看名单）
--   真实 SQL：WHERE lecture_id=? ORDER BY applied_at DESC
--   优化点：原索引 uk_lecture_user(lecture_id,user_id) 与
--           idx_lecture_status_queue(lecture_id,status,queue_no) 都以 lecture_id 开头，
--           但没有一个含 applied_at，排序只能 filesort。
--           新增 idx_lecture_applied(lecture_id, applied_at) 后变为反向索引扫描，
--           取 20 行就停，不再读 250 行再排。
-- ------------------------------------------------------------
SELECT '===== 场景 4：单讲座报名列表（对比新增索引前后）=====' AS msg;
SELECT '----- 优化前：走 uk_lecture_user，必然 filesort -----' AS msg;
EXPLAIN ANALYZE
SELECT id, user_id, status
FROM registration
IGNORE INDEX (idx_lecture_applied)
WHERE lecture_id = 1000001
ORDER BY applied_at DESC LIMIT 20;

SELECT '----- 优化后：新增 idx_lecture_applied(lecture_id, applied_at) -----' AS msg;
EXPLAIN ANALYZE
SELECT id, user_id, status
FROM registration
WHERE lecture_id = 1000001
ORDER BY applied_at DESC LIMIT 20;

-- ------------------------------------------------------------
-- 场景 5：用户名登录（登录接口的第一条 SQL）
--   真实 SQL：WHERE username=?  →  唯一索引 const，最多 1 行
--   考点：const 是 MySQL 最快的访问类型（查询优化阶段就定位到唯一行）
-- ------------------------------------------------------------
SELECT '===== 场景 5：用户名登录 =====' AS msg;
SELECT '----- 优化前：IGNORE 唯一索引，全表 50,010 行 -----' AS msg;
EXPLAIN ANALYZE
SELECT id, username, password, role_code
FROM sys_user
IGNORE INDEX (uk_username)
WHERE username = 'stu2024001';

SELECT '----- 优化后：uk_username，type=const -----' AS msg;
EXPLAIN ANALYZE
SELECT id, username, password, role_code
FROM sys_user
WHERE username = 'stu2024001';

-- ------------------------------------------------------------
-- 场景 6：统计某讲座的到场人数（统计域聚合）
--   真实 SQL：WHERE lecture_id=? AND status='CHECKED_IN' 的 COUNT(*)
--   考点：Extra=Using index 表示覆盖索引，不回表读任何一行数据页
-- ------------------------------------------------------------
SELECT '===== 场景 6：讲座到场人数（覆盖索引）=====' AS msg;
SELECT '----- 优化前：强制全表 -----' AS msg;
EXPLAIN ANALYZE
SELECT COUNT(*)
FROM registration
IGNORE INDEX (idx_user_status_applied, idx_status_applied, idx_lecture_status_queue,
              uk_lecture_user, idx_applied_at, idx_lecture_applied)
WHERE lecture_id = 1000001 AND status = 'CHECKED_IN';

SELECT '----- 优化后：idx_lecture_status_queue 覆盖索引 -----' AS msg;
EXPLAIN ANALYZE
SELECT COUNT(*)
FROM registration
WHERE lecture_id = 1000001 AND status = 'CHECKED_IN';

-- ------------------------------------------------------------
-- 场景 7：深分页（OFFSET 400000）
--   这是**反直觉**的一组，证据要如实记录，不要美化：
--   a) 现状：覆盖索引扫描 500,015 行 + filesort 400,020 行
--   b) 加 idx_applied_at 后优化器仍不走它（成本模型认为 filesort 更便宜）
--   c) 强制走 idx_applied_at 反向扫描：更慢
--      —— idx_applied_at(applied_at, id) 不含 user_id/status，
--         外层要这三列就必须逐个回表；40 万次随机回表远贵于内存排序
--   d) 延迟关联：子查询只取 id，是纯索引覆盖（不回表），
--      再按 20 个 id 回表 —— 这才是深分页真正的优化点
--   结论：深分页的瓶颈是「回表次数」，不是「扫描行数」。
--        把大范围扫描限制成只取主键，再点查 20 行，是唯一有效的改写方向；
--        要彻底根治仍然只能改产品口径（限制最大页 / 游标翻页）。
-- ------------------------------------------------------------
SELECT '===== 场景 7a：深分页现状（ORDER BY applied_at DESC OFFSET 400000）=====' AS msg;
EXPLAIN ANALYZE
SELECT id, user_id, status, applied_at
FROM registration
ORDER BY applied_at DESC LIMIT 20 OFFSET 400000;

SELECT '===== 场景 7b：强制走 idx_applied_at（反向扫描 + 40 万次回表）=====' AS msg;
SELECT '----- 注意：比 7a 更慢，因为每行都要回表取 user_id/status -----' AS msg;
EXPLAIN ANALYZE
SELECT id, user_id, status, applied_at
FROM registration
FORCE INDEX (idx_applied_at)
ORDER BY applied_at DESC, id DESC LIMIT 20 OFFSET 400000;

SELECT '===== 场景 7c：延迟关联改写（子查询只取 id，20 行再回表）=====' AS msg;
SELECT '----- 有效：把 40 万次回表压成 20 次 -----' AS msg;
EXPLAIN ANALYZE
SELECT r.id, r.user_id, r.status, r.applied_at
FROM registration r
INNER JOIN (
    SELECT id FROM registration ORDER BY applied_at DESC LIMIT 20 OFFSET 400000
) t ON r.id = t.id;

-- ------------------------------------------------------------
-- 场景 8：按时间范围查登录日志（审计/风控）
--   真实 SQL：WHERE login_time BETWEEN ? AND ? ORDER BY login_time DESC
--   期望索引：idx_login_time
--   取值用 2026-10-17（当日 2,561 条，造数脚本里的高密度日），
--   选没有数据的日子只会得到 "rows=0"，证明不了任何事
-- ------------------------------------------------------------
SELECT '===== 场景 8：登录日志按时间范围查询（2026-10-17，2,561 条）=====' AS msg;
SELECT '----- 优化前：IGNORE 全部索引 -----' AS msg;
EXPLAIN ANALYZE
SELECT id, username, login_time, success
FROM login_log
IGNORE INDEX (idx_login_time, idx_user_time, idx_username_success_time)
WHERE login_time BETWEEN '2026-10-17 00:00:00' AND '2026-10-17 23:59:59'
ORDER BY login_time DESC LIMIT 50;

SELECT '----- 优化后：idx_login_time 范围扫描 -----' AS msg;
EXPLAIN ANALYZE
SELECT id, username, login_time, success
FROM login_log
WHERE login_time BETWEEN '2026-10-17 00:00:00' AND '2026-10-17 23:59:59'
ORDER BY login_time DESC LIMIT 50;

-- ------------------------------------------------------------
-- 附：本次新增的两个索引（已写入 database/modules/02_lhg_registration.sql）
-- 加索引耗时实测：各约 1.4s（500,015 行，InnoDB 并行建索引）
-- ------------------------------------------------------------
SELECT '===== 附：registration 索引清单 =====' AS msg;
SELECT INDEX_NAME, GROUP_CONCAT(COLUMN_NAME ORDER BY SEQ_IN_INDEX) AS cols,
       IF(NON_UNIQUE = 0, 'UNIQUE', 'NORMAL') AS kind
FROM information_schema.STATISTICS
WHERE TABLE_SCHEMA = 'LectureSignPlatform' AND TABLE_NAME = 'registration'
GROUP BY INDEX_NAME, NON_UNIQUE
ORDER BY INDEX_NAME;
