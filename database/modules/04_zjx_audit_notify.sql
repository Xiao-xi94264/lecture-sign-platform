-- ============================================================
-- 04 审计 / 通知 / 资料（owner: zjx，2026-12-09 新增）
-- 表：login_log、operation_log、notification、lecture_material
-- ============================================================
--
-- 【为什么单独成一份，而不塞进 01】
-- 01 是"账号 + 讲座"两个核心域，已经 4 张表；这 4 张是**辅助表**（审计、通知、附件），
-- 生命周期与核心表不同：核心表随业务改，这 4 张基本定型。分开便于 lhg / lqk
-- 在自己的分片里加表时不会碰到本文件。
--
-- 【执行顺序】必须在 01 之后。本文件的三张表引用 01 的 sys_user / lecture。
-- 总装顺序固定为：01 → 02 → 03 → 04。
-- 原因：04 依赖 01，02 依赖 01，03 依赖 02；04 放最后是因为它引用 lecture，
--       而 lecture 在 01 里重建（DROP + CREATE），必须先于 04 完成。
--
-- 【审计表的两条设计决定，答辩可直接讲】
--   1. login_log / operation_log **不带 deleted、不带 update_time**。
--      审计日志是只追加（append-only）的，能被"修改"和"逻辑删除"的审计日志
--      在法律和测评上都不成立。这是有意的与业务表不同构。
--   2. 用户名、操作人名**冗余存一份字符串**，不只存 user_id。
--      因为用户被逻辑删除或被改真实姓名后，审计记录必须仍能回答"当时是谁做的"。
--      这是反范式（违反 3NF）但审计场景必需，答辩可说明取舍。
--
-- 【跨表关系】本分片内 4 张表全部建**物理外键**（同在 01 域侧，属辅助表）。
--   login_log.user_id        → sys_user.id   ON DELETE SET NULL
--   operation_log.operator_id→ sys_user.id   ON DELETE SET NULL
--   notification.user_id     → sys_user.id   ON DELETE CASCADE
--   notification.lecture_id  → lecture.id    ON DELETE CASCADE
--   lecture_material.lecture_id → lecture.id ON DELETE CASCADE
--   注意：notification.registration_id 指向 02 域的 registration，**不建外键**（跨域）。
-- ============================================================

-- 反序删除，保证本分片可重复执行
DROP TABLE IF EXISTS `notification`;
DROP TABLE IF EXISTS `lecture_material`;
DROP TABLE IF EXISTS `operation_log`;
DROP TABLE IF EXISTS `login_log`;

-- ------------------------------------------------------------
-- 登录日志（第 8 张表）：40 万行，是「100 万数据」的主力表
-- 主要查询：
--   a) 管理员查某用户最近登录：WHERE user_id = ? ORDER BY login_time DESC LIMIT 20
--   b) 安全排查按时间段：WHERE login_time BETWEEN ? AND ?
--   c) 暴力破解检测：WHERE username = ? AND success = 0 AND login_time > ?
-- 三个查询各配一个索引，正好用作「最左前缀 / 覆盖索引」优化素材。
-- ------------------------------------------------------------
CREATE TABLE `login_log` (
  `id`          BIGINT       NOT NULL               COMMENT '主键（雪花）',
  `user_id`     BIGINT       DEFAULT NULL           COMMENT '登录用户ID；账号不存在时失败记录为 NULL',
  `username`    VARCHAR(50)  NOT NULL               COMMENT '登录名冗余：用户改名/删除后仍可追溯',
  `login_ip`    VARCHAR(45)  NOT NULL               COMMENT '客户端 IP（45 位兼容 IPv6）',
  `user_agent`  VARCHAR(255) DEFAULT NULL           COMMENT 'User-Agent（超长截断到 255）',
  `login_type`  TINYINT      NOT NULL DEFAULT 1     COMMENT '1 账号密码 2 Token 续期 3 主动登出',
  `success`     TINYINT      NOT NULL DEFAULT 1     COMMENT '1 成功 0 失败',
  `fail_reason` VARCHAR(100) DEFAULT NULL           COMMENT '失败原因：密码错误 / 账号禁用 / 账号不存在',
  `login_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录业务时间，区间查询基准',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '入库时间',
  PRIMARY KEY (`id`),
  -- 查询 a：我的登录记录 / 管理员查指定用户
  KEY `idx_user_time` (`user_id`, `login_time`),
  -- 查询 b：时间段统计（按天登录量，用于折线图）
  KEY `idx_login_time` (`login_time`),
  -- 查询 c：按登录名 + 失败标记查异常（含 username，避免回表）
  KEY `idx_username_success_time` (`username`, `success`, `login_time`),
  CONSTRAINT `fk_login_log_user`
    FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`)
    ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='登录审计日志（只追加）';

-- ------------------------------------------------------------
-- 操作日志（第 10 张表）：1 万行
-- 与 status_log 的分工：
--   status_log  只记「报名单状态」的流转，业务强相关，由状态机写
--   operation_log 记「人做了什么管理动作」，如启停账号、强制取消、关闭讲座
-- 两者互补，答辩时可解释"为什么有两套日志"。
-- ------------------------------------------------------------
CREATE TABLE `operation_log` (
  `id`            BIGINT       NOT NULL             COMMENT '主键（雪花）',
  `operator_id`   BIGINT       DEFAULT NULL         COMMENT '操作人ID；定时任务/系统动作写 NULL',
  `operator_name` VARCHAR(50)  NOT NULL             COMMENT '操作人姓名冗余（同上，审计必需）',
  `module`        VARCHAR(32)  NOT NULL             COMMENT '模块：USER / LECTURE / REGISTRATION / CHECKIN / FEEDBACK',
  `action`        VARCHAR(64)  NOT NULL             COMMENT '动作：DISABLE_USER / FORCE_CANCEL / CLOSE_LECTURE / ARCHIVE_LECTURE',
  `target_type`   VARCHAR(32)  DEFAULT NULL         COMMENT '目标对象类型，与 module 可同可不同',
  `target_id`     BIGINT       DEFAULT NULL         COMMENT '目标对象ID',
  `detail`        VARCHAR(500) DEFAULT NULL         COMMENT '变更详情：建议存 {"before":...,"after":...} 的 JSON 摘要',
  `ip`            VARCHAR(45)  DEFAULT NULL         COMMENT '操作来源 IP',
  `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_operator_time` (`operator_id`, `create_time`),
  KEY `idx_module_action_time` (`module`, `action`, `create_time`),
  KEY `idx_target` (`target_type`, `target_id`),
  KEY `idx_create_time` (`create_time`),
  CONSTRAINT `fk_operation_log_user`
    FOREIGN KEY (`operator_id`) REFERENCES `sys_user` (`id`)
    ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='管理端操作审计日志（只追加）';

-- ------------------------------------------------------------
-- 站内通知（第 9 张表）：2 万行
-- 补的是业务闭环缺口：候补转正后原「候补中」用户不知道，只能自己刷新看。
-- 类型对应真实触发点：
--   1 候补转正  ← RegistrationStateMachine 从 WAITLISTED 转 REGISTERED
--   2 讲座变更  ← 主办方改时间/地点
--   3 系统公告  ← 管理员群发
--   4 评价提醒  ← 讲座结束后定时任务（CronJob 触发）
-- ------------------------------------------------------------
CREATE TABLE `notification` (
  `id`              BIGINT       NOT NULL           COMMENT '主键（雪花）',
  `user_id`         BIGINT       NOT NULL           COMMENT '接收人ID，物理外键 → sys_user.id',
  `title`           VARCHAR(100) NOT NULL           COMMENT '通知标题（列表页展示）',
  `content`         VARCHAR(500) DEFAULT NULL       COMMENT '通知正文',
  `type`            TINYINT      NOT NULL DEFAULT 1 COMMENT '1 候补转正 2 讲座变更 3 系统公告 4 评价提醒',
  `lecture_id`      BIGINT       DEFAULT NULL       COMMENT '关联讲座ID，物理外键 → lecture.id',
  `registration_id` BIGINT       DEFAULT NULL       COMMENT '关联报名单ID，逻辑外键 → 02 域 registration（跨域不建约束）',
  `read_flag`       TINYINT      NOT NULL DEFAULT 0 COMMENT '0 未读 1 已读',
  `read_time`       DATETIME     DEFAULT NULL       COMMENT '首次标记已读的时间',
  `deleted`         TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 正常 1 已删除',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  -- 未读数角标：WHERE user_id=? AND read_flag=0，走最左两列即可，无需回表
  KEY `idx_user_read_time` (`user_id`, `read_flag`, `create_time`),
  KEY `idx_lecture` (`lecture_id`),
  CONSTRAINT `fk_notification_user`
    FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`)
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_notification_lecture`
    FOREIGN KEY (`lecture_id`) REFERENCES `lecture` (`id`)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='站内通知';

-- ------------------------------------------------------------
-- 讲座资料（第 12 张表）：5 千行
-- visible_after_checkin 是个有业务含义的开关：
--   1 = 只有签到过的学生才能下载 PPT/看录播，防止"只领资料不听讲"
-- 前端详情页据此决定「下载」按钮是否置灰，后端在下载接口再做一次校验。
-- ------------------------------------------------------------
CREATE TABLE `lecture_material` (
  `id`                    BIGINT       NOT NULL           COMMENT '主键（雪花）',
  `lecture_id`            BIGINT       NOT NULL           COMMENT '讲座ID，物理外键 → lecture.id',
  `name`                  VARCHAR(100) NOT NULL           COMMENT '资料名称，如「第 3 讲-PPT」',
  `type`                  TINYINT      NOT NULL DEFAULT 1 COMMENT '1 PPT 2 录播 3 文档 4 外链',
  `url`                   VARCHAR(500) NOT NULL           COMMENT '下载/播放地址',
  `size_bytes`            BIGINT       DEFAULT NULL       COMMENT '文件字节数；外链为 NULL',
  `uploader_id`           BIGINT       DEFAULT NULL       COMMENT '上传人ID，物理外键 → sys_user.id',
  `visible_after_checkin` TINYINT      NOT NULL DEFAULT 0 COMMENT '1 仅签到后可见 0 公开',
  `deleted`               TINYINT      NOT NULL DEFAULT 0 COMMENT '逻辑删除：0 正常 1 已删除',
  `create_time`           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`           DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_lecture` (`lecture_id`),
  KEY `idx_uploader` (`uploader_id`),
  CONSTRAINT `fk_material_lecture`
    FOREIGN KEY (`lecture_id`) REFERENCES `lecture` (`id`)
    ON DELETE CASCADE ON UPDATE CASCADE,
  CONSTRAINT `fk_material_uploader`
    FOREIGN KEY (`uploader_id`) REFERENCES `sys_user` (`id`)
    ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='讲座资料（PPT/录播/文档）';
