-- ============================================================
-- 09_sql_optimize_evidence.sql
-- 目的：在百万级真实数据上，用 EXPLAIN ANALYZE 证明「联合索引到底省了多少」
-- 跑法：mysql ... -D LectureSignPlatform < 09_sql_optimize_evidence.sql
-- 记录：每条 EXPLAIN ANALYZE 的 actual time 就是实测耗时
-- ============================================================

-- ---------- 场景 1：学生个人中心「我的报名」 ----------
-- 走联合索引 (user_id, status, lecture_id)
EXPLAIN ANALYZE
SELECT r.id, r.status, r.applied_at, r.lecture_id
  FROM registration r
 WHERE r.user_id = 2000001
   AND r.status IN ('REGISTERED', 'ATTENDED', 'EVALUATED')
 ORDER BY r.applied_at DESC;

-- 禁用该索引后的对照（模拟"没建联合索引"时的样子）
EXPLAIN ANALYZE
SELECT r.id, r.status, r.applied_at, r.lecture_id
  FROM registration r IGNORE INDEX (idx_reg_user_status_lecture)
 WHERE r.user_id = 2000001
   AND r.status IN ('REGISTERED', 'ATTENDED', 'EVALUATED')
 ORDER BY r.applied_at DESC;

-- ---------- 场景 2：某场讲座的报名人数（师资端看板） ----------
EXPLAIN ANALYZE
SELECT COUNT(*) FROM registration
 WHERE lecture_id = 10000001 AND status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED');

EXPLAIN ANALYZE
SELECT COUNT(*) FROM registration IGNORE INDEX (idx_reg_lecture_status, idx_reg_lecture_status_2)
 WHERE lecture_id = 10000001 AND status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED');

-- ---------- 场景 3：首页讲座列表分页 ----------
EXPLAIN ANALYZE
SELECT id, title, start_time FROM lecture
 WHERE status = 1 AND deleted = 0
 ORDER BY start_time DESC
 LIMIT 20;

EXPLAIN ANALYZE
SELECT id, title, start_time FROM lecture IGNORE INDEX (idx_lec_status_start)
 WHERE status = 1 AND deleted = 0
 ORDER BY start_time DESC
 LIMIT 20;
