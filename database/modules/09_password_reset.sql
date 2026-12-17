-- =============================================================
-- 09_password_reset.sql  忘记密码 → 提交申请 → 管理员重置
-- 2026-12-17
--
-- 设计说明：
--   1. 学生端不提供"直接改密码"的忘记密码通道（那等于只要知道学号就能改别人密码），
--      只允许提交一条申请，由管理员核验后把密码重置为初始密码。
--   2. 一个学号同一时间只允许有一条 status=0 的待处理申请：
--      查重走应用层 + 下面的联合索引，避免连点五次生成五条待办。
--   3. 申请记录不做逻辑删除：它是一条审计凭证，管理员点错了也要留痕。
-- =============================================================

CREATE TABLE IF NOT EXISTS `password_reset_request` (
  `id`         bigint       NOT NULL                COMMENT '主键（雪花）',
  `student_no` varchar(20)  NOT NULL                COMMENT '学号（同时也是登录名）',
  `real_name`  varchar(50)  NOT NULL                COMMENT '姓名，供管理员核对',
  `contact`    varchar(100) DEFAULT NULL            COMMENT '联系方式（手机/邮箱），便于核实身份',
  `reason`     varchar(255) DEFAULT NULL            COMMENT '申请说明',
  `status`     tinyint      NOT NULL DEFAULT '0'    COMMENT '0 待审核 1 已重置 2 已拒绝',
  `remark`     varchar(255) DEFAULT NULL            COMMENT '管理员处理备注',
  `handler_id` bigint       DEFAULT NULL            COMMENT '处理人（管理员）ID',
  `handle_time` datetime    DEFAULT NULL            COMMENT '处理时间',
  `create_time` datetime    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` datetime    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status_create` (`status`, `create_time`),
  KEY `idx_student_status` (`student_no`, `status`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '忘记密码申请单（管理员审核后重置为初始密码）';