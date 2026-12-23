-- =============================================================
-- 核心统计 SQL 清单（G12 讲座签到与反馈平台）
-- 库：lecturesignplatform   引擎：InnoDB
-- 用途：课程设计提交物之一；同时是前端统计页与后台报表的口径来源
-- 约定：
--   1) 所有查询都带 deleted = 0（逻辑删除）
--   2) "有效报名" = REGISTERED / CHECKED_IN / ATTENDED / EVALUATED
--   3) "已到场"   = CHECKED_IN / ATTENDED / EVALUATED
--   4) 时间过滤一律用区间比较（>= / <），不对索引列做函数运算
-- =============================================================

-- -------------------------------------------------------------
-- Q0 全表行数底账（报告「表 2 数据规模」的出处）
-- 口径：COUNT(*) 全表；del = 逻辑删除行数（本项目尚未发生逻辑删除）
-- -------------------------------------------------------------
SELECT 'registration' AS 表名, COUNT(*) AS 行数, SUM(deleted=1) AS 逻辑删除 FROM registration
UNION ALL SELECT 'status_log',             COUNT(*), SUM(deleted=1) FROM status_log
UNION ALL SELECT 'checkin_record',         COUNT(*), SUM(deleted=1) FROM checkin_record
UNION ALL SELECT 'feedback',               COUNT(*), SUM(deleted=1) FROM feedback
UNION ALL SELECT 'lecture',                COUNT(*), SUM(deleted=1) FROM lecture
UNION ALL SELECT 'sys_user',               COUNT(*), SUM(deleted=1) FROM sys_user
UNION ALL SELECT 'venue_seat',             COUNT(*), 0 FROM venue_seat
UNION ALL SELECT 'venue_route',            COUNT(*), 0 FROM venue_route
UNION ALL SELECT 'venue',                  COUNT(*), SUM(deleted=1) FROM venue
UNION ALL SELECT 'lecture_category',       COUNT(*), SUM(deleted=1) FROM lecture_category
UNION ALL SELECT 'lecture_material',       COUNT(*), SUM(deleted=1) FROM lecture_material
UNION ALL SELECT 'notification',           COUNT(*), SUM(deleted=1) FROM notification
UNION ALL SELECT 'sys_role',               COUNT(*), SUM(deleted=1) FROM sys_role
UNION ALL SELECT 'login_log',              COUNT(*), 0 FROM login_log
UNION ALL SELECT 'operation_log',          COUNT(*), 0 FROM operation_log
UNION ALL SELECT 'password_reset_request', COUNT(*), 0 FROM password_reset_request;

-- -------------------------------------------------------------
-- Q1 全站总览：讲座数、有效报名数、签到数、评价数、平均分
-- 口径：与后端 /api/stats/overview 一致，供首页大屏与答辩核验
-- -------------------------------------------------------------
SELECT
    (SELECT COUNT(*) FROM lecture WHERE deleted = 0)                                      AS 讲座总数,
    (SELECT COUNT(*) FROM registration WHERE deleted = 0
        AND status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED'))                 AS 有效报名数,
    (SELECT COUNT(*) FROM checkin_record WHERE deleted = 0)                               AS 签到记录数,
    (SELECT COUNT(*) FROM feedback WHERE deleted = 0)                                     AS 评价数,
    (SELECT ROUND(AVG(score), 2) FROM feedback WHERE deleted = 0)                         AS 平均分;

-- -------------------------------------------------------------
-- Q2 报名状态分布（生命周期顺序）
-- 口径：与前端「报名状态分布」图一致；REGISTERED 展示为「待签到」
-- 说明：8 个状态按业务生命周期排序，便于评审一眼看出漏斗形状
-- -------------------------------------------------------------
SELECT status AS 状态,
       CASE status
            WHEN 'WAITLISTED' THEN '候补中'
            WHEN 'REGISTERED' THEN '待签到'
            WHEN 'CHECKED_IN' THEN '已签到'
            WHEN 'ATTENDED'  THEN '已听讲'
            WHEN 'EVALUATED' THEN '已评价'
            WHEN 'NO_SHOW'   THEN '未到场'
            WHEN 'CANCELLED' THEN '已取消'
            WHEN 'ARCHIVED'  THEN '已归档'
       END AS 中文名,
       COUNT(*) AS 数量
FROM registration
WHERE deleted = 0
GROUP BY status
ORDER BY FIELD(status,'WAITLISTED','REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW','CANCELLED','ARCHIVED');

-- -------------------------------------------------------------
-- Q3 报名转化率 Top10（按讲座）
-- 口径：有效报名数 / 容量；capacity = 0 视为不限名额，单列输出
-- 说明：只统计 2026-09-01 之后开场的讲座，避免扫全表 27 万场
-- -------------------------------------------------------------
SELECT l.id                                   AS 讲座ID,
       LEFT(l.title, 28)                      AS 讲座标题,
       l.capacity                             AS 容量,
       COUNT(r.id)                            AS 有效报名,
       CASE WHEN l.capacity > 0
            THEN CONCAT(ROUND(COUNT(r.id) * 100.0 / l.capacity, 1), '%')
            ELSE '不限名额' END                AS 报名率
FROM lecture l
JOIN registration r
      ON r.lecture_id = l.id
     AND r.deleted = 0
     AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')
WHERE l.deleted = 0
  AND l.start_time >= '2026-09-01'
GROUP BY l.id, l.title, l.capacity
ORDER BY 有效报名 DESC
LIMIT 10;

-- -------------------------------------------------------------
-- Q4 出勤率（按讲座，近 60 天已开场的场次）
-- 口径：已到场（CHECKED_IN/ATTENDED/EVALUATED）/ 应到（有效报名 + 未到场）
-- 说明：分母必须包含 NO_SHOW，否则出勤率恒为 100%，失去意义；
--       CANCELLED / WAITLISTED 属于未占位或已释放名额，不计入分母
-- -------------------------------------------------------------
SELECT l.id                                        AS 讲座ID,
       LEFT(l.title, 24)                            AS 讲座标题,
       COUNT(r.id)                                 AS 应到人数,
       SUM(r.status IN ('CHECKED_IN','ATTENDED','EVALUATED')) AS 已到场,
       SUM(r.status = 'NO_SHOW')                   AS 未到场,
       CONCAT(ROUND(SUM(r.status IN ('CHECKED_IN','ATTENDED','EVALUATED')) * 100.0
              / NULLIF(COUNT(r.id), 0), 1), '%')   AS 出勤率
FROM lecture l
JOIN registration r
      ON r.lecture_id = l.id AND r.deleted = 0
     AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW')
WHERE l.deleted = 0
  AND l.start_time >= DATE_SUB('2026-12-21', INTERVAL 60 DAY)
  AND l.start_time <  '2026-12-21'
GROUP BY l.id, l.title
HAVING COUNT(r.id) >= 20
ORDER BY 出勤率 DESC, 应到人数 DESC
LIMIT 10;

-- -------------------------------------------------------------
-- Q5 学生活跃度 Top20
-- 口径：有效报名场次、实际到场场次、评价场次
-- -------------------------------------------------------------
SELECT r.user_id                                  AS 用户ID,
       u.username                                 AS 学号,
       u.real_name                                AS 姓名,
       COUNT(*)                                   AS 有效报名,
       SUM(r.status IN ('CHECKED_IN','ATTENDED','EVALUATED')) AS 已到场,
       SUM(r.status = 'EVALUATED')                AS 已评价
FROM registration r
JOIN sys_user u ON u.id = r.user_id AND u.deleted = 0
WHERE r.deleted = 0
  AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')
GROUP BY r.user_id, u.username, u.real_name
ORDER BY 有效报名 DESC, 已到场 DESC
LIMIT 20;

-- -------------------------------------------------------------
-- Q6 候补堆积分析（Top10 缺位最严重的讲座）
-- 口径：候补人数、最小候补序号；用于提醒主办方增加场次
-- 说明：走 idx_lecture_status_queue，避免全表扫描
-- -------------------------------------------------------------
SELECT r.lecture_id                               AS 讲座ID,
       LEFT(l.title, 24)                         AS 讲座标题,
       l.capacity                                AS 容量,
       COUNT(*)                                  AS 候补人数,
       MIN(r.queue_no)                           AS 最小候补号
FROM registration r
JOIN lecture l ON l.id = r.lecture_id AND l.deleted = 0
WHERE r.deleted = 0
  AND r.status = 'WAITLISTED'
GROUP BY r.lecture_id, l.title, l.capacity
ORDER BY 候补人数 DESC
LIMIT 10;

-- -------------------------------------------------------------
-- Q7 场地承接量与到场质量
-- 口径：承接讲座数、累计报名、累计到场、平均实到人数、场地出勤率
-- 说明：不直接用「报名/座位数」算上座率 —— 合成数据把 30 万场讲座
--       摊到 25 个场地上，单场报名均值只有个位数，上座率会普遍失真
-- -------------------------------------------------------------
SELECT v.name                                      AS 场地,
       v.building                                  AS 楼栋,
       v.room_no                                   AS 房间号,
       v.capacity                                  AS 座位数,
       COUNT(DISTINCT l.id)                        AS 承接讲座数,
       SUM(t.reg_cnt)                              AS 累计报名,
       SUM(t.att_cnt)                              AS 累计到场,
       ROUND(SUM(t.att_cnt) / NULLIF(SUM(t.reg_cnt), 0) * 100, 1) AS 场地出勤率,
       ROUND(AVG(t.att_cnt), 1)                    AS 单场平均实到
FROM venue v
LEFT JOIN lecture l ON l.venue_id = v.id AND l.deleted = 0
LEFT JOIN (
      SELECT lecture_id,
             COUNT(*) AS reg_cnt,
             SUM(status IN ('CHECKED_IN','ATTENDED','EVALUATED')) AS att_cnt
      FROM registration
      WHERE deleted = 0
        AND status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW')
      GROUP BY lecture_id
) t ON t.lecture_id = l.id
WHERE v.deleted = 0
GROUP BY v.name, v.building, v.room_no, v.capacity
ORDER BY 承接讲座数 DESC, 场地出勤率 DESC;

-- -------------------------------------------------------------
-- Q8 近 14 天报名趋势
-- 口径：按报名日期（applied_at）统计新增报名与取消数
-- 说明：WHERE 里用裸列做区间比较（不用 DATE(applied_at) 包住），
--       保证 idx_user_status_applied 的最左列可被下推；DATE() 只出现在
--       投影与分组里。上界必须显式给出 —— 合成数据的报名时间一直排到
--       2027 年 6 月，只写下界会把未来数据一起算进来
-- -------------------------------------------------------------
SELECT DATE(applied_at)                            AS 日期,
       SUM(status <> 'CANCELLED')                  AS 新增报名,
       SUM(status =  'CANCELLED')                  AS 取消数,
       COUNT(*)                                    AS 当日总量
FROM registration
WHERE deleted = 0
  AND applied_at >= DATE_SUB('2026-12-21', INTERVAL 14 DAY)
  AND applied_at <  '2026-12-22'
GROUP BY DATE(applied_at)
ORDER BY 日期;

-- -------------------------------------------------------------
-- Q9 主办方工作量与质量
-- 口径：发布讲座数、平均容量、平均出勤率
-- -------------------------------------------------------------
SELECT u.username                                  AS 主办方账号,
       u.real_name                                 AS 姓名,
       COUNT(DISTINCT l.id)                        AS 发布讲座数,
       ROUND(AVG(l.capacity), 0)                   AS 平均容量,
       COUNT(r.id)                                 AS 累计报名,
       SUM(r.status IN ('CHECKED_IN','ATTENDED','EVALUATED')) AS 累计到场
FROM lecture l
JOIN sys_user u ON u.id = l.organizer_id AND u.deleted = 0
LEFT JOIN registration r
       ON r.lecture_id = l.id AND r.deleted = 0
      AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')
WHERE l.deleted = 0
GROUP BY u.username, u.real_name
ORDER BY 发布讲座数 DESC
LIMIT 15;

-- -------------------------------------------------------------
-- Q10 容量超卖自检（数据质量校验）
-- 口径：有效报名数 > 容量的讲座，正常结果应为 0 行
-- 说明：这是并发控制的最终校验，比接口日志更可信
-- -------------------------------------------------------------
SELECT COUNT(*) AS 超卖讲座数
FROM (
    SELECT r.lecture_id, COUNT(*) AS cnt
    FROM registration r
    WHERE r.deleted = 0
      AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')
    GROUP BY r.lecture_id
) s
JOIN lecture l ON l.id = s.lecture_id AND l.deleted = 0
WHERE l.capacity > 0 AND s.cnt > l.capacity;

-- -------------------------------------------------------------
-- Q11 评价分数分布与满意度
-- 口径：1–5 分各档数量、加权平均分、好评率（≥4 分）
-- -------------------------------------------------------------
SELECT score                                        AS 分数,
       COUNT(*)                                     AS 数量,
       CONCAT(ROUND(COUNT(*) * 100.0 / SUM(COUNT(*)) OVER (), 2), '%') AS 占比
FROM feedback
WHERE deleted = 0
GROUP BY score
ORDER BY score DESC;

SELECT ROUND(AVG(score), 2)                          AS 平均分,
       CONCAT(ROUND(SUM(score >= 4) * 100.0 / COUNT(*), 2), '%') AS 好评率,
       COUNT(*)                                      AS 评价总数
FROM feedback
WHERE deleted = 0;

-- =============================================================
-- 索引使用说明（与 evidence/01 呼应）
--   registration：idx_user_status_applied(user_id,status,applied_at)
--                  idx_lecture_status_queue(lecture_id,status,queue_no)
--                  uk_lecture_user(lecture_id,user_id)
--   lecture     ：(start_time) 区间过滤，避免对索引列做函数运算
--   checkin_record / feedback：lecture_id、registration_id 外键自动带索引
-- 百万级数据下 Q1 与 Q2 主要耗时在聚合扫描，线上由 Redis 缓存兜住
-- =============================================================
