-- ============================================================
-- bulk-100w.sql —— 100 万规模数据生成（owner: zjx）
-- ============================================================
--
-- 【目标】把项目从 seed 的 ~150 行扩到 130 万行以上，满足高级数据库课
--        "核心数据 ≥100 万条" 的硬门槛（原评分表：不足 100 万触发降档）。
--
-- 【最终分布】
--   sys_user            +50,000       学生账号（种子 10 + 造 5 万）
--   lecture             +1,990        讲座（种子 10 + 造 1990 = 2000 场）
--   registration        +500,000      报名（2000 场 × 250 人）
--   status_log          +200,000      状态流转日志（每条正取报名一条）
--   checkin_record      +80,000       签到
--   feedback            +60,000       评价
--   login_log           +400,000      登录日志
--   notification        +20,000       站内通知
--   operation_log       +10,000       操作日志
--   lecture_material    +5,000        讲座资料
--   ───────────────────────────────
--   合计新增            1,326,990   （加种子约 133 万，留出 33% 余量防误删扣减）
--
-- 【执行方式】DataGrip → 选中库 ctts_g12（本地开发为 lecturesignplatform）→ 打开本文件 →
--             全部选中（Ctrl+A）→ Ctrl+Enter 执行。
--             ❗ 必须用 DataGrip 的 "Execute as script"（Ctrl+Shift+Enter 或
--             右键 → Run SQL Script），因为本文件含 DELIMITER，逐条执行会报错。
--
-- 【执行前置】
--   1. 已按顺序导入 database/schema.sql（12 张表）
--   2. 已导入 database/seed.sql（种子，否则 lecture 2001~2010 不存在）
--   3. 磁盘至少有 800MB 余量（500 万行 + 索引约占 600-800MB）
--
-- 【耗时】本机 SSD 约 3-6 分钟；容器内约 6-12 分钟。
--
-- 【反复执行】脚本开头会清理上一次生成的数据（按 ID 段识别），可以重复跑。
--            清理用的是 DELETE 按 id 范围，不会碰种子数据（种子 id 都很小）。
-- ============================================================

SET NAMES utf8mb4;

-- 造数期间关闭外键检查（域内物理外键会让每次 insert 回查父表，慢数倍）
-- 造完必须打开，末尾有对应语句
SET FOREIGN_KEY_CHECKS = 0;
SET UNIQUE_CHECKS = 0;
SET autocommit = 0;

-- 审计日志的「不可删」触发器在 database/triggers/ 里，
-- 会挡住下面第 0 步的清理 DELETE。这里显式提权：
-- 只对当前会话生效，脚本结束前会设回 0，不会留下永久后门。
SET @lsp_allow_audit_mutation = 1;

-- ------------------------------------------------------------
-- 0. 清理上一次生成的数据（按 ID 段，避免误删种子）
-- ------------------------------------------------------------
DELETE FROM `feedback`        WHERE `id` BETWEEN 800000001 AND 800100000;
DELETE FROM `checkin_record`  WHERE `id` BETWEEN 700000001 AND 700100000;
DELETE FROM `status_log`      WHERE `id` BETWEEN 600000001 AND 600300000;
DELETE FROM `registration`    WHERE `id` BETWEEN 300000001 AND 300600000;
DELETE FROM `notification`    WHERE `id` BETWEEN 950000001 AND 950100000;
DELETE FROM `operation_log`   WHERE `id` BETWEEN 960000001 AND 960100000;
DELETE FROM `lecture_material`WHERE `id` BETWEEN 970000001 AND 970100000;
DELETE FROM `login_log`       WHERE `id` BETWEEN 900000001 AND 900500000;
DELETE FROM `lecture`         WHERE `id` BETWEEN 1000001  AND 1010000;
DELETE FROM `sys_user`        WHERE `id` BETWEEN 5000001  AND 6000000;
COMMIT;

-- ------------------------------------------------------------
-- 1. 序号表：一次生成 1..500000，后续各表都用它做 INSERT ... SELECT
--    cte_max_recursion_depth 默认 1000，必须调大，否则递归 CTE 直接报错
-- ------------------------------------------------------------
SET SESSION cte_max_recursion_depth = 600000;

DROP TEMPORARY TABLE IF EXISTS `seq`;
CREATE TEMPORARY TABLE `seq` (`n` BIGINT NOT NULL PRIMARY KEY);
INSERT INTO `seq` (`n`)
WITH RECURSIVE t (n) AS (
    SELECT 1
    UNION ALL
    SELECT n + 1 FROM t WHERE n < 500000
)
SELECT n FROM t;

-- ------------------------------------------------------------
-- 2. 学生账号 5 万个（id 段 5000001~5050000）
--    统一密码 LSP@2026，BCrypt 密文与 seed 一致
--    student_no 唯一键：直接用学号段 2022000001 起，天然不重复
-- ------------------------------------------------------------
INSERT INTO `sys_user`
    (`id`, `username`, `password`, `real_name`, `role_code`, `student_no`,
     `college`, `class_name`, `phone`, `email`, `status`)
SELECT
    5000000 + s.n,
    CONCAT('stu_', LPAD(s.n, 6, '0')),
    '$2a$10$JEnzIVsb8VdMbAMz.IxAeernfWor7XorJOkAHkncb35xzdODr66AC',
    CONCAT('学生', LPAD(s.n, 5, '0')),
    1,
    CONCAT('2022', LPAD(s.n, 6, '0')),
    '计算机科学与技术学院',
    CONCAT('软工', LPAD(2000 + (s.n % 4), 4, '0'), ' 班'),
    CONCAT('138', LPAD(s.n % 100000000, 8, '0')),
    CONCAT('stu', s.n, '@example.edu.cn'),
    1
FROM `seq` s
WHERE s.n <= 50000;

COMMIT;   -- 每段单独提交：130 万行放一个事务会把 innodb_redo_log_capacity(默认100MB) 打满，
          -- 日志里会出现 "Redo log writer is waiting for a new redo log file" 并卡住。

-- ------------------------------------------------------------
-- 3. 讲座 1990 场（id 段 1000001~1001990）
--    start_time 从 2026-01-01 起，每场间隔 4 小时（约覆盖全年）
--    capacity 统一 100 —— 每场造 250 条报名，正好 100 正取 + 150 候补，
--    候补队列有内容可演示，且「名额是否占满」的 SQL 有真实数据可验
-- ------------------------------------------------------------
INSERT INTO `lecture`
    (`id`, `title`, `speaker`, `speaker_title`, `organizer_id`, `category_id`,
     `location`, `start_time`, `end_time`, `capacity`, `status`, `sign_code`, `description`)
SELECT
    1000000 + s.n,
    CONCAT('批量讲座 ', LPAD(s.n, 5, '0'), ' - ',
           ELT(1 + (s.n % 6), '学术前沿', '技术实践', '就业指导', '校园文化', '通识教育', '安全教育')),
    CONCAT('讲师', LPAD(1 + (s.n % 200), 3, '0')),
    ELT(1 + (s.n % 3), '教授', '副教授', '高级工程师'),
    1002,                                              -- 统一挂在种子主办方名下
    2101 + (s.n % 6),
    CONCAT('第', 1 + (s.n % 5), '教学楼 ', 101 + (s.n % 20), ' 教室'),
    '2026-01-01 08:00:00' + INTERVAL (s.n * 4) HOUR,
    '2026-01-01 10:00:00' + INTERVAL (s.n * 4) HOUR,
    100,
    CASE WHEN s.n % 10 = 0 THEN 1 ELSE 4 END,          -- 90% 已结束，10% 已发布
    CONCAT('QB', LPAD(s.n, 6, '0')),
    CONCAT('批量生成的演示讲座，编号 ', s.n, '，用于百万级数据测试。')
FROM `seq` s
WHERE s.n <= 1990;

COMMIT;

-- ------------------------------------------------------------
-- 4. 报名 50 万条（id 段 300000001~300500000）
--    每场讲座 250 人：k = (n-1) % 250
--      k < 100  → REGISTERED（正取，占名额）
--      k >= 100 → WAITLISTED（候补，queue_no = k-99）
--    user 分配：offset = (场次 * 37) % 50000，再 + k，
--    同一场内 k 互不相同 → (lecture_id, user_id) 唯一，满足 uk_lecture_user
-- ------------------------------------------------------------
INSERT INTO `registration`
    (`id`, `lecture_id`, `user_id`, `status`, `queue_no`, `applied_at`, `remark`)
SELECT
    300000000 + s.n,
    1000001 + ((s.n - 1) DIV 250),
    5000000 + ((((s.n - 1) DIV 250) * 37 + ((s.n - 1) MOD 250)) MOD 50000) + 1,
    CASE WHEN ((s.n - 1) MOD 250) < 100 THEN 'REGISTERED' ELSE 'WAITLISTED' END,
    CASE WHEN ((s.n - 1) MOD 250) < 100 THEN NULL
         ELSE ((s.n - 1) MOD 250) - 99 END,
    '2026-01-01 08:00:00' + INTERVAL ((s.n - 1) DIV 250) * 4 HOUR
                          - INTERVAL (((s.n - 1) MOD 250) * 3) MINUTE,
    NULL
FROM `seq` s
WHERE s.n <= 500000;

COMMIT;   -- 50 万报名一次提交，redo log 不再跨段累积

-- ------------------------------------------------------------
-- 5. 状态日志 20 万条（id 段 600000001~600200000）
--    给每条 REGISTERED 报名补一条「首次报名」日志（from_status = NULL）
--    正好 2000 场 × 100 人 = 20 万
--    后续流转（CHECKED_IN / EVALUATED）不在这里补，由 checkin/feedback 段对应
-- ------------------------------------------------------------
INSERT INTO `status_log`
    (`id`, `registration_id`, `from_status`, `to_status`, `operator_id`, `operator_type`, `remark`, `create_time`)
SELECT
    600000000 + r.rn,
    r.id,
    NULL,
    'REGISTERED',
    r.user_id,
    'USER',
    '用户提交报名',
    r.applied_at
FROM (
    SELECT `id`, `user_id`, `applied_at`,
           ROW_NUMBER() OVER (ORDER BY `id`) AS rn
    FROM `registration`
    WHERE `status` = 'REGISTERED'
      AND `id` >= 300000001          -- 只取本次造的数据，排除 seed 的 3001~3014
) r
WHERE r.rn <= 200000;

COMMIT;

-- ------------------------------------------------------------
-- 6. 签到 8 万条（id 段 700000001~700080000）
--    从 REGISTERED 里按 id 顺序取前 8 万条，checkin_time = 报名时间 + 7 天
--    uk_registration(registration_id, deleted) 保证一单一条
-- ------------------------------------------------------------
INSERT INTO `checkin_record`
    (`id`, `registration_id`, `lecture_id`, `checkin_code`, `checkin_time`,
     `checkin_method`, `operator_id`)
SELECT
    700000000 + r.rn,
    r.id,
    r.lecture_id,
    CONCAT('QB', LPAD(r.lecture_id - 1000000, 6, '0')),
    r.applied_at + INTERVAL 7 DAY,
    CASE WHEN r.rn % 3 = 0 THEN 2 ELSE 1 END,
    CASE WHEN r.rn % 3 = 0 THEN 1002 ELSE NULL END
FROM (
    SELECT `id`, `lecture_id`, `applied_at`,
           ROW_NUMBER() OVER (ORDER BY `id`) AS rn
    FROM `registration`
    WHERE `status` = 'REGISTERED'
      AND `id` >= 300000001          -- 同上，排除 seed 报名
) r
WHERE r.rn <= 80000;

COMMIT;

-- ------------------------------------------------------------
-- 7. 评价 6 万条（id 段 800000001~800060000）
--    从已签到里取 6 万，score 用 1-5 的确定性分布（加权偏高分，更接近真实）
--    content 留少量为空，测试前端"只打分不写评语"
-- ------------------------------------------------------------
INSERT INTO `feedback`
    (`id`, `registration_id`, `lecture_id`, `score`, `content`, `anonymous`)
SELECT
    800000000 + c.rn,
    c.registration_id,
    c.lecture_id,
    ELT(1 + (c.rn % 5), 5, 5, 4, 4, 3),
    CASE WHEN c.rn % 7 = 0 THEN NULL
         ELSE ELT(1 + (c.rn % 4),
                  '内容充实，讲师讲解清晰。',
                  '案例贴近实际，收获很大。',
                  '时间安排稍紧，希望下次多留提问环节。',
                  '整体不错，期待后续系列讲座。')
    END,
    CASE WHEN c.rn % 5 = 0 THEN 1 ELSE 0 END
FROM (
    SELECT `registration_id`, `lecture_id`,
           ROW_NUMBER() OVER (ORDER BY `id`) AS rn
    FROM `checkin_record`
    WHERE `id` >= 700000001            -- 只取本次造的签到，排除 seed 的 4001~4007
) c
WHERE c.rn <= 60000;

COMMIT;

-- ------------------------------------------------------------
-- 8. 登录日志 40 万条（id 段 900000001~900400000）
--    login_time 从 2026-06-01 起，每条间隔 30 秒 → 覆盖约 139 天
--    95% 成功，5% 失败；失败原因轮换三种，供"异常登录"页筛选
-- ------------------------------------------------------------
INSERT INTO `login_log`
    (`id`, `user_id`, `username`, `login_ip`, `user_agent`, `login_type`,
     `success`, `fail_reason`, `login_time`)
SELECT
    900000000 + s.n,
    u.id,
    u.username,
    CONCAT('10.', 1 + (s.n % 254), '.', 1 + (s.n DIV 254) % 254, '.', 1 + (s.n % 200)),
    ELT(1 + (s.n % 3),
        'Mozilla/5.0 (Windows NT 10.0; Win64; x64) Chrome/120.0',
        'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Safari/17.0',
        'Mozilla/5.0 (iPhone; CPU iPhone OS 17_0) Mobile Safari'),
    CASE WHEN s.n % 17 = 0 THEN 3 ELSE 1 END,
    CASE WHEN s.n % 20 = 0 THEN 0 ELSE 1 END,
    CASE WHEN s.n % 20 <> 0 THEN NULL
         WHEN s.n % 60 = 0 THEN '账号已禁用'
         WHEN s.n % 40 = 0 THEN '账号不存在'
         ELSE '密码错误' END,
    '2026-06-01 00:00:00' + INTERVAL (s.n * 30) SECOND
FROM `seq` s
JOIN `sys_user` u ON u.id = 5000000 + (s.n % 50000) + 1
WHERE s.n <= 400000;

COMMIT;   -- 40 万登录日志单独提交

-- ------------------------------------------------------------
-- 9. 站内通知 2 万条（id 段 950000001~950020000）
--    四种 type 轮换，75% 已读
-- ------------------------------------------------------------
INSERT INTO `notification`
    (`id`, `user_id`, `title`, `content`, `type`, `lecture_id`, `read_flag`, `read_time`, `create_time`)
SELECT
    950000000 + s.n,
    5000000 + (s.n % 50000) + 1,
    ELT(1 + (s.n % 4), '候补转正成功', '讲座时间变更', '系统维护公告', '邀请您评价本次讲座'),
    CONCAT('这是第 ', s.n, ' 条批量生成的站内通知，用于未读数与分页测试。'),
    1 + (s.n % 4),
    1000000 + (s.n % 1990) + 1,
    CASE WHEN s.n % 4 = 0 THEN 0 ELSE 1 END,
    CASE WHEN s.n % 4 = 0 THEN NULL
         ELSE '2026-08-01 00:00:00' + INTERVAL (s.n * 60) SECOND END,
    '2026-07-01 00:00:00' + INTERVAL (s.n * 60) SECOND
FROM `seq` s
WHERE s.n <= 20000;

COMMIT;

-- ------------------------------------------------------------
-- 10. 操作日志 1 万条（id 段 960000001~960010000）
--     operator 在三个种子账号间轮换，模块/动作取有限枚举
-- ------------------------------------------------------------
INSERT INTO `operation_log`
    (`id`, `operator_id`, `operator_name`, `module`, `action`, `target_type`,
     `target_id`, `detail`, `ip`, `create_time`)
SELECT
    960000000 + s.n,
    ELT(1 + (s.n % 3), 1001, 1002, 1003),
    ELT(1 + (s.n % 3), '系统管理员', '张老师', '李同学'),
    ELT(1 + (s.n % 4), 'USER', 'LECTURE', 'REGISTRATION', 'CHECKIN'),
    ELT(1 + (s.n % 3), 'DISABLE_USER', 'CLOSE_LECTURE', 'FORCE_CANCEL'),
    ELT(1 + (s.n % 3), 'sys_user', 'lecture', 'registration'),
    5000000 + (s.n % 50000) + 1,
    CONCAT('{"batch":', s.n, ',"reason":"批量生成的操作记录"}'),
    CONCAT('192.168.1.', 1 + (s.n % 250)),
    '2026-09-01 00:00:00' + INTERVAL (s.n * 120) SECOND
FROM `seq` s
WHERE s.n <= 10000;

COMMIT;

-- ------------------------------------------------------------
-- 11. 讲座资料 5 千条（id 段 970000001~970005000）
-- ------------------------------------------------------------
INSERT INTO `lecture_material`
    (`id`, `lecture_id`, `name`, `type`, `url`, `size_bytes`, `uploader_id`, `visible_after_checkin`)
SELECT
    970000000 + s.n,
    1000000 + (s.n % 1990) + 1,
    CONCAT('第 ', s.n, ' 份资料-', ELT(1 + (s.n % 4), '.pptx', '.mp4', '.pdf', '.docx')),
    1 + (s.n % 4),
    CONCAT('/files/batch/', s.n, ELT(1 + (s.n % 4), '.pptx', '.mp4', '.pdf', '.docx')),
    1048576 * (1 + (s.n % 500)),
    1002,
    CASE WHEN s.n % 3 = 0 THEN 1 ELSE 0 END
FROM `seq` s
WHERE s.n <= 5000;

COMMIT;

COMMIT;

-- ------------------------------------------------------------
-- 12. 恢复设置（必须执行，否则后续应用的插入会绕过外键与唯一校验）
-- ------------------------------------------------------------
SET autocommit = 1;
SET UNIQUE_CHECKS = 1;
SET FOREIGN_KEY_CHECKS = 1;
-- 撤销审计触发器提权，恢复正常「默认拒绝」
SET @lsp_allow_audit_mutation = 0;

DROP TEMPORARY TABLE IF EXISTS `seq`;
ANALYZE TABLE `sys_user`, `lecture`, `registration`, `status_log`,
              `checkin_record`, `feedback`, `login_log`, `notification`,
              `operation_log`, `lecture_material`;

-- ------------------------------------------------------------
-- 13. 自检：跑完这里应当看到总数 ≥ 1,300,000
-- ------------------------------------------------------------
SELECT 'sys_user'        AS t, COUNT(*) AS rows_cnt FROM `sys_user`
UNION ALL SELECT 'lecture',          COUNT(*) FROM `lecture`
UNION ALL SELECT 'registration',     COUNT(*) FROM `registration`
UNION ALL SELECT 'status_log',       COUNT(*) FROM `status_log`
UNION ALL SELECT 'checkin_record',   COUNT(*) FROM `checkin_record`
UNION ALL SELECT 'feedback',         COUNT(*) FROM `feedback`
UNION ALL SELECT 'login_log',        COUNT(*) FROM `login_log`
UNION ALL SELECT 'notification',     COUNT(*) FROM `notification`
UNION ALL SELECT 'operation_log',    COUNT(*) FROM `operation_log`
UNION ALL SELECT 'lecture_material', COUNT(*) FROM `lecture_material`
UNION ALL SELECT '=== 合计 ===', (
    (SELECT COUNT(*) FROM `sys_user`) + (SELECT COUNT(*) FROM `lecture`)
  + (SELECT COUNT(*) FROM `registration`) + (SELECT COUNT(*) FROM `status_log`)
  + (SELECT COUNT(*) FROM `checkin_record`) + (SELECT COUNT(*) FROM `feedback`)
  + (SELECT COUNT(*) FROM `login_log`) + (SELECT COUNT(*) FROM `notification`)
  + (SELECT COUNT(*) FROM `operation_log`) + (SELECT COUNT(*) FROM `lecture_material`)
);
