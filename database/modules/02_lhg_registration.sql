-- =============================================================
-- 02_lhg_registration.sql
-- owner: lhg    域: registration（报名 / 名额并发限流 / 候补 / 状态日志）
-- 建表约定（全组统一）：
--   1. 主键 BIGINT + 雪花（应用层 ASSIGN_ID 生成），禁止自增
--   2. 时间字段统一 DATETIME（不用 TIMESTAMP，避免时区坑）
--   3. 逻辑删除 deleted TINYINT DEFAULT 0
--   4. 字符集 utf8mb4 / utf8mb4_0900_ai_ci
--   5. 本文件不写 USE、不写库名（库名由命令行 / 容器环境变量指定，Windows 与 Linux 大小写敏感度不同）
-- 依赖：lecture.id、sys_user.id（逻辑外键，不建物理外键，便于分片按序总装）
-- =============================================================

DROP TABLE IF EXISTS `status_log`;
DROP TABLE IF EXISTS `registration`;

-- -------------------------------------------------------------
-- 报名单
-- 状态：REGISTERED 已报名 / WAITLISTED 候补 / CHECKED_IN 已签到
--       ATTENDED 已听讲 / EVALUATED 已评价 / ARCHIVED 已归档
--       NO_SHOW 未签到取消 / CANCELLED 用户取消
-- -------------------------------------------------------------
CREATE TABLE `registration` (
  `id`          BIGINT       NOT NULL                 COMMENT '主键，雪花ID（应用层生成）',
  `lecture_id`  BIGINT       NOT NULL                 COMMENT '讲座ID（逻辑外键 → lecture.id）',
  `user_id`     BIGINT       NOT NULL                 COMMENT '报名用户ID（逻辑外键 → sys_user.id）',
  `status`      VARCHAR(20)  NOT NULL DEFAULT 'REGISTERED'
                                                      COMMENT '报名单状态，取值见类注释 / RegistrationStatus 枚举',
  `queue_no`    INT          DEFAULT NULL             COMMENT '候补序号，仅 WAITLISTED 有值，1 为队首；转正后置 NULL',
  `applied_at`  DATETIME     NOT NULL                 COMMENT '报名提交时间（候补排序、未签到判定的基准时间）',
  `approved_by` BIGINT       DEFAULT NULL             COMMENT '审核人ID（管理员 / 主讲人）',
  `approved_at` DATETIME     DEFAULT NULL             COMMENT '审核时间',
  `remark`      VARCHAR(200) DEFAULT NULL             COMMENT '备注：取消原因 / 未签到说明 / 转正原因',
  `deleted`     TINYINT      NOT NULL DEFAULT 0       COMMENT '逻辑删除：0 正常 1 删除',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  -- 唯一键：同一讲座同一用户只能有一条记录。
  -- 取消后"重新报名"不新插一条，而是把原记录从 CANCELLED 复活（见 RegistrationStateMachine），
  -- 因此本唯一键永远不会和逻辑删除冲突。
  UNIQUE KEY `uk_lecture_user` (`lecture_id`, `user_id`),
  -- 我的报名：user_id + status 过滤 + 时间倒序
  KEY `idx_user_status_applied` (`user_id`, `status`, `applied_at`),
  -- 候补队列 / 某讲座报名列表：lecture_id + status 过滤，queue_no 用于队首定位
  KEY `idx_lecture_status_queue` (`lecture_id`, `status`, `queue_no`),
  -- 定时任务扫描 NO_SHOW 候选
  KEY `idx_status_applied` (`status`, `applied_at`),
  -- 2026-12-09 新增（数据库课索引优化证据，见 database/evidence/01-index-optimization.md）：
  -- 单讲座报名名单按 applied_at 倒序：原有两个以 lecture_id 开头的索引都不含 applied_at，
  -- 排序只能 filesort；本索引让查询变反向索引扫描、取 20 行即停（实测 6.5 倍）
  KEY `idx_lecture_applied` (`lecture_id`, `applied_at`),
  -- 全站最近报名（深分页）：延迟关联改写后子查询只取 id，需要一条纯时间序索引
  -- 才能不回表；注意优化器不会主动选它，必须配合改写 SQL 或 FORCE INDEX
  KEY `idx_applied_at` (`applied_at`, `id`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '报名单（lhg：报名 / 名额限流 / 候补）';

-- -------------------------------------------------------------
-- 报名状态流转日志
-- 铁律：registration.status 的每一次变更，都由 RegistrationStateMachine.transit() 往本表写一条，
--       其他模块（auth / lecture / checkin）禁止直接 update registration 表。
-- -------------------------------------------------------------
CREATE TABLE `status_log` (
  `id`              BIGINT       NOT NULL            COMMENT '主键，雪花ID',
  `registration_id` BIGINT       NOT NULL            COMMENT '报名单ID（逻辑外键 → registration.id）',
  `from_status`     VARCHAR(20)  DEFAULT NULL        COMMENT '变更前状态，首次报名为 NULL',
  `to_status`       VARCHAR(20)  NOT NULL            COMMENT '变更后状态',
  `operator_id`     BIGINT       DEFAULT NULL        COMMENT '操作人ID：用户本人 / 管理员 / 主讲人；定时任务为 NULL',
  `operator_type`   VARCHAR(20)  NOT NULL DEFAULT 'USER'
                                                     COMMENT '操作来源：USER 用户 / ADMIN 管理端 / SYSTEM 定时任务',
  `remark`          VARCHAR(200) DEFAULT NULL        COMMENT '流转说明',
  `deleted`         TINYINT      NOT NULL DEFAULT 0  COMMENT '逻辑删除：0 正常 1 删除',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_registration_time` (`registration_id`, `create_time`),
  KEY `idx_create_time` (`create_time`),
  -- 域内物理外键（2026-12-09 定稿）：状态日志必须依附于一条真实报名单。
  -- 与 01/04 分片口径一致 —— 域内物理、跨域逻辑。
  -- registration 被物理删除时日志一并清除；逻辑删除不受影响（不触发外键动作）。
  CONSTRAINT `fk_status_log_registration`
    FOREIGN KEY (`registration_id`) REFERENCES `registration` (`id`)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '报名状态流转日志（状态机统一写入）';