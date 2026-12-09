-- ============================================================
-- 01_audit_and_capacity.sql —— 触发器（owner: zjx）
-- ============================================================
--
-- 【为什么只有两个触发器，而不是三个】
-- 上一版计划里我提议了「报名插入后自动写 status_log」。实际核对代码后必须撤回：
--   lhg 的 RegistrationStateMachine.transit() 已经在应用层写 status_log，
--   再叠一个触发器 → 每次流转写两条日志 → 状态日志页会出现重复行，
--   答辩演示时会被当场指出「日志重复」。
-- 所以触发器只做**应用层做不到**的事，不做应用层已经做好的事。
--
-- 【两个触发器的定位】
--   1. trg_registration_capacity_guard  数据库层的**最后一道防超卖**
--      应用层用「条件更新 + 影响行数判断」控制并发，但任何直连数据库的
--      导入脚本、运维手改、批量任务都会绕过应用层。触发器兜住这一层。
--      答辩价值：题库「事务与并发控制」可讲「双保险」，比只讲乐观锁更深。
--
--   2. trg_*_audit_immutable  审计日志**不可改、不可删**
--      login_log / operation_log 是 append-only 表，但表结构本身无法阻止
--      UPDATE / DELETE。用触发器把它变成硬约束，这是「合规审计」的标准做法。
--      答辩价值：题库「为什么审计表要反范式存用户名」+「数据完整性如何保证」
--      可以连起来讲：不可篡改靠触发器，可追溯到人靠冗余字段。
--
-- 【批量运维的例外通道】
--   审计不可改的触发器会挡住 database/data-gen/bulk-100w.sql 的清理语句。
--   因此设计了一个会话级变量 @lsp_allow_audit_mutation：
--     默认 0 → 任何 UPDATE/DELETE 都被 SIGNAL 拒绝
--     显式设为 1 → 放行（只允许运维/造数脚本在当次会话内提权）
--   这是「默认拒绝 + 显式提权」，比直接去掉触发器或加一个 bypass 用户更安全
--   （会话结束变量自动失效，不留后门）。
--
-- 【执行顺序】必须在 schema.sql 之后（表要先存在）。
--   DataGrip：打开本文件 → Ctrl+A → Ctrl+Shift+Enter（Run SQL Script）。
--   含 DELIMITER，逐条执行会报语法错误。
-- ============================================================

SET NAMES utf8mb4;

-- ------------------------------------------------------------
-- 1. 名额守卫：正取插入前校验，满额则拒绝
-- ------------------------------------------------------------
-- 判定口径与 RegistrationStatus.isOccupyingSeat() 完全一致：
--   REGISTERED / CHECKED_IN / ATTENDED / EVALUATED 占名额
--   WAITLISTED / CANCELLED / NO_SHOW / ARCHIVED 不占
-- 容量 <= 0 表示不限名额，直接放行（与 lecture.capacity 的约定一致）
-- ------------------------------------------------------------
DROP TRIGGER IF EXISTS `trg_registration_capacity_guard`;

DELIMITER $$

CREATE TRIGGER `trg_registration_capacity_guard`
BEFORE INSERT ON `registration`
FOR EACH ROW
BEGIN
    DECLARE v_capacity  INT DEFAULT NULL;
    DECLARE v_occupied  INT DEFAULT 0;

    -- 只有「正取」占名额；候补、取消不进这个分支
    IF NEW.`status` = 'REGISTERED' THEN

        SELECT `capacity` INTO v_capacity
        FROM `lecture`
        WHERE `id` = NEW.`lecture_id`;

        -- capacity 为 NULL（讲座不存在）时交给应用层报错；
        -- capacity <= 0 表示不限名额，放行
        IF v_capacity IS NOT NULL AND v_capacity > 0 THEN

            SELECT COUNT(*) INTO v_occupied
            FROM `registration`
            WHERE `lecture_id` = NEW.`lecture_id`
              AND `deleted` = 0
              AND `status` IN ('REGISTERED', 'CHECKED_IN', 'ATTENDED', 'EVALUATED');

            IF v_occupied >= v_capacity THEN
                SIGNAL SQLSTATE '45000'
                    SET MESSAGE_TEXT = 'LSP-20002: 讲座名额已满（数据库层兜底拦截，请转为候补）';
            END IF;
        END IF;
    END IF;
END$$

-- ------------------------------------------------------------
-- 2. 审计日志不可修改（login_log）
-- ------------------------------------------------------------
DROP TRIGGER IF EXISTS `trg_login_log_no_update`;
CREATE TRIGGER `trg_login_log_no_update`
BEFORE UPDATE ON `login_log`
FOR EACH ROW
BEGIN
    IF COALESCE(@lsp_allow_audit_mutation, 0) = 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'LSP-40001: 登录审计日志只允许追加，禁止 UPDATE';
    END IF;
END$$

DROP TRIGGER IF EXISTS `trg_login_log_no_delete`;
CREATE TRIGGER `trg_login_log_no_delete`
BEFORE DELETE ON `login_log`
FOR EACH ROW
BEGIN
    IF COALESCE(@lsp_allow_audit_mutation, 0) = 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'LSP-40002: 登录审计日志只允许追加，禁止 DELETE（保留期未到不得清理）';
    END IF;
END$$

-- ------------------------------------------------------------
-- 3. 审计日志不可修改（operation_log）
-- ------------------------------------------------------------
DROP TRIGGER IF EXISTS `trg_operation_log_no_update`;
CREATE TRIGGER `trg_operation_log_no_update`
BEFORE UPDATE ON `operation_log`
FOR EACH ROW
BEGIN
    IF COALESCE(@lsp_allow_audit_mutation, 0) = 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'LSP-40003: 操作审计日志只允许追加，禁止 UPDATE';
    END IF;
END$$

DROP TRIGGER IF EXISTS `trg_operation_log_no_delete`;
CREATE TRIGGER `trg_operation_log_no_delete`
BEFORE DELETE ON `operation_log`
FOR EACH ROW
BEGIN
    IF COALESCE(@lsp_allow_audit_mutation, 0) = 0 THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'LSP-40004: 操作审计日志只允许追加，禁止 DELETE（保留期未到不得清理）';
    END IF;
END$$

DELIMITER ;

-- ------------------------------------------------------------
-- 4. 自检
-- ------------------------------------------------------------
SELECT TRIGGER_NAME, EVENT_MANIPULATION, EVENT_OBJECT_TABLE, ACTION_TIMING
FROM information_schema.TRIGGERS
WHERE TRIGGER_SCHEMA = DATABASE()
ORDER BY EVENT_OBJECT_TABLE, ACTION_TIMING, EVENT_MANIPULATION;

-- 预期 5 条：
--   trg_login_log_no_delete      DELETE  login_log       BEFORE
--   trg_login_log_no_update      UPDATE  login_log       BEFORE
--   trg_operation_log_no_delete  DELETE  operation_log   BEFORE
--   trg_operation_log_no_update  UPDATE  operation_log   BEFORE
--   trg_registration_capacity_guard INSERT registration  BEFORE
