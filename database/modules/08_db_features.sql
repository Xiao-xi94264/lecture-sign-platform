-- ============================================================
-- 08_db_features.sql  —— 数据库技术亮点：联合索引 / 唯一约束 / SQL 优化
-- 适用库：ctts_g12（容器 / K8s）；本地开发库为 lecturesignplatform，脚本本身不含库名
-- 说明：本脚本只做索引与约束，不改表结构语义，可重复执行。
-- ============================================================

-- ---------- 1. 联合索引 ----------
-- 1.1 报名表：按「状态 + 报名时间」做的时间轴查询（统计报名趋势、导出待审核）
ALTER TABLE registration ADD INDEX idx_reg_status_applied (status, applied_at);

-- 1.2 报名表：学生个人中心「我的报名」按用户 + 状态过滤，覆盖索引，避免回表
ALTER TABLE registration ADD INDEX idx_reg_user_status_lecture (user_id, status, lecture_id);

-- 1.3 报名表：某场讲座的签到名单（讲座 + 状态）
ALTER TABLE registration ADD INDEX idx_reg_lecture_status (lecture_id, status);

-- 1.4 签到表：某场讲座按时间排序的签到流水（讲座 + 签到时间）
ALTER TABLE checkin_record ADD INDEX idx_chk_lecture_time (lecture_id, checkin_time);

-- 1.5 讲座表：主办方工作台「我举办的讲座」按主办方 + 状态 + 开讲时间排序
ALTER TABLE lecture ADD INDEX idx_lec_organizer_status_start (organizer_id, status, start_time);

-- 1.6 讲座表：首页列表按状态 + 开讲时间倒序分页
ALTER TABLE lecture ADD INDEX idx_lec_status_start (status, start_time);

-- 1.7 讲座表：按分类 + 状态检索
ALTER TABLE lecture ADD INDEX idx_lec_category_status (category_id, status);

-- ---------- 2. 唯一约束（幂等/防重） ----------
-- 已有：registration(lecture_id, user_id) 唯一 —— 同一人同一讲座不能重复报名
-- 已有：registration(lecture_id, seat_no) 唯一 —— 同一座位不能被两个人占
-- 已有：venue_seat(venue_id, seat_no) 唯一 —— 场地内座位号唯一
-- 已有：sys_user(student_no) / sys_user(employee_no) 唯一 —— 学号工号唯一
-- 此处补充：讲座签到码唯一（防止二维码被猜解重复使用）
ALTER TABLE lecture ADD UNIQUE INDEX uk_lecture_sign_code (sign_code);

-- ---------- 3. 供 SQL 优化对比使用的统计（执行计划证据见 docs/db-tech-evidence.md） ----------
-- 常用慢查询 1：某学生全部报名及讲座信息
--   SELECT r.id, r.status, r.applied_at, l.title, l.start_time
--     FROM registration r JOIN lecture l ON l.id = r.lecture_id
--    WHERE r.user_id = ? ORDER BY r.applied_at DESC;
-- 常用慢查询 2：某场讲座的报名/签到人数
--   SELECT SUM(status IN ('REGISTERED','ATTENDED','EVALUATED','CHECKED_IN')) reg,
--          SUM(status IN ('ATTENDED','EVALUATED')) attended
--     FROM registration WHERE lecture_id = ?;
-- 常用慢查询 3：平台总览（百万级）
--   SELECT status, COUNT(*) FROM registration GROUP BY status;
