-- ============================================================
-- 03 签到核销 + 评价（owner: lqk）
-- 表：checkin_record、feedback
-- ============================================================
--
-- 【本域是流程终点，建表时注意两点】
-- 1. checkin_record 依赖 registration.id，feedback 也依赖 registration.id，
--    不要直接依赖 user_id + lecture_id 两个字段，否则后面改报名规则时两处都要改。
-- 2. feedback 的评分字段限 1-5，建表时加 CHECK 约束或在 Service 层校验，
--    统计页的"平均分"直接依赖这个范围。
--
-- 【与其他域的关系】
-- ● 依赖 02 的 registration（必须先建）
-- ● 统计接口读取 01/02/03 三张表的数据，只读不写
--
-- 公共字段与建表模板见 01_zjx_user_lecture.sql 顶部注释，规则完全一致。
-- 说明：本域与 registration 为逻辑关联，不建物理外键；lecture_id 作为冗余列，
-- 仅用于按讲座维度聚合统计与列表展示，避免每次查询都联表回 registration。
-- ============================================================

-- ------------------------------------------------------------
-- 反序删除（2026-12-09 修正：原来用 CREATE TABLE IF NOT EXISTS，重跑分片时
-- 旧表不会被重建，改了字段也生效不了。现在与 01/02/04 统一为 DROP + CREATE）
-- ------------------------------------------------------------
DROP TABLE IF EXISTS `feedback`;
DROP TABLE IF EXISTS `checkin_record`;

-- ------------------------------------------------------------
-- 签到核销记录：一条有效报名记录对应一条签到记录（uk_registration）
-- ------------------------------------------------------------
CREATE TABLE `checkin_record` (
    id              BIGINT       NOT NULL COMMENT '主键（雪花算法生成）',
    registration_id BIGINT       NOT NULL COMMENT '报名记录 ID，关联 registration.id（核心关联键）',
    lecture_id      BIGINT       NOT NULL COMMENT '讲座 ID（冗余，按讲座统计/列表用）',
    checkin_code    VARCHAR(32)  NULL     COMMENT '本次核销使用的签到码（审计留存，自助签到可为空）',
    checkin_time    DATETIME     NOT NULL COMMENT '签到时间',
    checkin_method  TINYINT      NOT NULL DEFAULT 1 COMMENT '签到方式：1 自助签到 2 主讲人手动核销 3 批量核销',
    operator_id     BIGINT       NULL     COMMENT '核销操作人 ID（主讲人/管理员）；学生自助签到为空',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 正常 1 已删除',
    PRIMARY KEY (id),
    -- 同一报名记录只能签到一次；配合逻辑删除，(registration_id, deleted) 唯一
    UNIQUE KEY uk_registration (registration_id, deleted),
    KEY idx_lecture (lecture_id),
    KEY idx_checkin_time (checkin_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='签到核销记录';

-- ------------------------------------------------------------
-- 讲座评价：一条有效报名记录对应一条评价；评分限 1-5
-- ------------------------------------------------------------
CREATE TABLE `feedback` (
    id              BIGINT       NOT NULL COMMENT '主键（雪花算法生成）',
    registration_id BIGINT       NOT NULL COMMENT '报名记录 ID，关联 registration.id（核心关联键）',
    lecture_id      BIGINT       NOT NULL COMMENT '讲座 ID（冗余，按讲座均分统计/列表用）',
    score           TINYINT      NOT NULL COMMENT '评分，1-5 分',
    content         VARCHAR(500) NULL     COMMENT '评语，可空（允许只打分不写评语）',
    anonymous       TINYINT      NOT NULL DEFAULT 0 COMMENT '是否匿名：0 否 1 是；匿名时列表不展示评价人',
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    deleted         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 正常 1 已删除',
    PRIMARY KEY (id),
    UNIQUE KEY uk_registration (registration_id, deleted),
    KEY idx_lecture (lecture_id),
    CONSTRAINT chk_feedback_score CHECK (score BETWEEN 1 AND 5)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='讲座评价';
