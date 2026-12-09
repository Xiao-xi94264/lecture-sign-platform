-- ============================================================
-- 01 账号权限 + 讲座发布（owner: zjx）
-- 表：sys_role、sys_user、lecture
-- ============================================================
--
-- 【三条硬规则，三人一样】
-- 1. 本文件内不写 CREATE DATABASE、不写 USE、不出现库名。
--    库由客户端的当前 schema 决定（DataGrip 里就是 Console 顶部选中的库）。
-- 2. 引擎 InnoDB，字符集 utf8mb4，排序规则 utf8mb4_0900_ai_ci。
-- 3. 主键 id 用 BIGINT，值由应用侧雪花算法填充（MyBatis-Plus ASSIGN_ID），
--    不要写 AUTO_INCREMENT，否则不同表的主键策略不一致，外键类型会打架。
--
-- 【每张表都要带的公共字段】
--   create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
--   update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
--   deleted     TINYINT      NOT NULL DEFAULT 0 COMMENT '0 正常 1 已删除'
--
-- 【跨表关系：域内物理、跨域逻辑】2026-12-09 定稿，配合高级数据库课评分
--   ● 域内（同一 owner、同一分片内）建**物理外键**：
--       lecture.category_id → lecture_category.id
--       login_log.user_id / operation_log.operator_id / notification.user_id
--       / lecture_material.lecture_id → 各自父表（在 04 分片）
--       status_log.registration_id → registration.id（在 02 分片）
--   ● 跨域（不同 owner）**保持逻辑外键**，不建约束：
--       registration.lecture_id / user_id、checkin_record.registration_id、
--       feedback.registration_id
--   理由：域内一致性由数据库兜底，跨域解耦由应用层保证，两人不会因为
--   "父表还没建好" 而互相阻塞。答辩时按此口径解释外键取舍（题库第 31 题）。
--
--   ⚠️ 物理外键的代价：批量造数（100 万条）前必须
--      SET FOREIGN_KEY_CHECKS = 0; 造完再 SET FOREIGN_KEY_CHECKS = 1;
--      否则 50 万条 registration 的父表检查会把造数时间拉长数倍。
-- ============================================================

-- 【字符集声明，必须保留，不要删】
-- 本行是整份 schema 的第一条可执行语句（01 永远是拼接的第一个分片），
-- 放在分片里而不是总装文件里，是为了避免"重新 cat 总装"时被覆盖丢失。
-- 不声明时，docker-entrypoint-initdb.d 里的 mysql 客户端可能以 latin1 连接，
-- 文件中的中文会被当作 Latin-1 再以 utf8mb4 存储，形成双重编码
-- （HEX 呈现 C3A7C2B3C2BB，正确应为 E7B3BB...），JDBC 读出来就是乱码。
-- 2026-12-07 与 12-09 两次实际踩过。
SET NAMES utf8mb4;

-- 反序删除，保证本分片可重复执行（lecture 引用 lecture_category，必须先删）
DROP TABLE IF EXISTS `lecture`;
DROP TABLE IF EXISTS `lecture_category`;
DROP TABLE IF EXISTS `sys_user`;
DROP TABLE IF EXISTS `sys_role`;

-- ------------------------------------------------------------
-- 角色字典：3 条（1 学生 / 2 主办方 / 3 管理员）
-- 定稿：sys_user 单角色 role_code INT，本表只作字典，不建 sys_user_role
-- ------------------------------------------------------------
CREATE TABLE `sys_role` (
  `id`          BIGINT       NOT NULL                COMMENT '主键（雪花；seed 用手写 1/2/3）',
  `role_code`   INT          NOT NULL                COMMENT '角色码：1 学生 2 主办方 3 管理员（与 Role 枚举 @EnumValue 对齐）',
  `role_name`   VARCHAR(32)  NOT NULL                COMMENT '角色名',
  `description` VARCHAR(200) DEFAULT NULL            COMMENT '权限边界说明',
  `deleted`     TINYINT      NOT NULL DEFAULT 0      COMMENT '逻辑删除：0 正常 1 已删除',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_role_code` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色字典';

-- ------------------------------------------------------------
-- 用户：学生 / 主办方 / 管理员共用一张表
-- 唯一键 uk_username、uk_student_no 均不含 deleted —— 逻辑删除后不可复用，
-- 避免历史报名单指向歧义。注册查重必须绕开 MyBatis-Plus 的 deleted=0 过滤，
-- 否则会撞唯一键抛 DuplicateKeyException 而不是提示「用户名已存在」。
-- ------------------------------------------------------------
CREATE TABLE `sys_user` (
  `id`              BIGINT       NOT NULL              COMMENT '主键（雪花；seed 用 1001~1010）',
  `username`        VARCHAR(50)  NOT NULL              COMMENT '登录名，唯一',
  `password`        VARCHAR(100) NOT NULL              COMMENT 'BCrypt 密文（$2a$10$ 开头，60 字符）',
  `real_name`       VARCHAR(50)  NOT NULL              COMMENT '真实姓名',
  `role_code`       INT          NOT NULL DEFAULT 1    COMMENT '角色码，逻辑关联 sys_role.role_code（单角色）',
  `student_no`      VARCHAR(20)  DEFAULT NULL          COMMENT '学号，学生必填、教师/管理员为 NULL',
  `college`         VARCHAR(100) DEFAULT NULL          COMMENT '学院',
  `class_name`      VARCHAR(50)  DEFAULT NULL          COMMENT '班级',
  `phone`           VARCHAR(20)  DEFAULT NULL          COMMENT '手机号',
  `email`           VARCHAR(100) DEFAULT NULL          COMMENT '邮箱',
  `avatar`          VARCHAR(255) DEFAULT NULL          COMMENT '头像 URL',
  `status`          TINYINT      NOT NULL DEFAULT 1    COMMENT '账号状态：1 启用 0 禁用（/api/users/{id}/status）',
  `last_login_time` DATETIME     DEFAULT NULL          COMMENT '最近登录时间',
  `deleted`         TINYINT      NOT NULL DEFAULT 0    COMMENT '逻辑删除：0 正常 1 已删除',
  `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_username` (`username`),
  UNIQUE KEY `uk_student_no` (`student_no`),
  KEY `idx_role_code` (`role_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='平台用户（学生/主办方/管理员）';

-- ------------------------------------------------------------
-- 讲座分类字典（第 11 张表，2026-12-09 新增）
-- 业务理由：lecture 原来没有分类字段，前端列表无法按「学术 / 就业 / 文化」
-- 筛选，只能靠标题模糊匹配。建字典表后 lecture.category_id 可建索引，
-- 分类筛选走 idx_category，不必全表扫描 + LIKE。
-- 数据量：固定 6 条，由 seed 灌入，不参与 100 万造数。
-- 与 lecture 同属 01 域，故建**物理外键**（域内一致性由数据库兜底）。
-- ------------------------------------------------------------
CREATE TABLE `lecture_category` (
  `id`          BIGINT       NOT NULL               COMMENT '主键（雪花；seed 用手写 2101~2106）',
  `code`        VARCHAR(32)  NOT NULL               COMMENT '分类编码：ACADEMIC 学术 / CAREER 就业 / CULTURE 文化 / TECH 技术 / LIFE 生活 / OTHER 其他',
  `name`        VARCHAR(50)  NOT NULL               COMMENT '分类名称（前端下拉展示）',
  `sort_no`     INT          NOT NULL DEFAULT 0     COMMENT '排序号，越小越靠前',
  `deleted`     TINYINT      NOT NULL DEFAULT 0     COMMENT '逻辑删除：0 正常 1 已删除',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_code` (`code`),
  KEY `idx_sort_no` (`sort_no`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='讲座分类字典';

-- ------------------------------------------------------------
-- 讲座：发布流程起点
-- 1. status 存 int code，对齐 LectureStatus 6 态：
--    DRAFT(0) PUBLISHED(1) CLOSED(2) ONGOING(3) FINISHED(4) ARCHIVED(5)
--    已同步：common/enums/LectureStatus.java 已改为 6 态并按此顺序编号，
--    原 CANCELLED(4) 已删除（取消语义由逻辑删除 + 归档承担）。code 值即对外契约，
--    已入库的 0~5 不得重排，新增状态只能往后追加。
-- 2. capacity 默认 0，0 或 <0 表示不限名额（对齐 lhg 的 LectureBrief.unlimited()）。
-- 3. sign_code 发布时生成，供 lqk 核销；未发布为 NULL，只建普通索引不设唯一键。
-- 4. 报名模块的 LectureBrief 只读 id/title/location/start_time/end_time/
--    capacity/status 七个字段，列名不得改；status 由适配层 code→name 转字符串。
-- ------------------------------------------------------------
CREATE TABLE `lecture` (
  `id`            BIGINT       NOT NULL               COMMENT '主键（雪花；seed 用 2001~2010）',
  `title`         VARCHAR(100) NOT NULL               COMMENT '讲座标题',
  `speaker`       VARCHAR(50)  NOT NULL               COMMENT '主讲人姓名',
  `speaker_title` VARCHAR(50)  DEFAULT NULL           COMMENT '主讲人头衔',
  `organizer_id`  BIGINT       NOT NULL               COMMENT '主办方/创建人，逻辑关联 sys_user.id',
  `category_id`   BIGINT       DEFAULT NULL           COMMENT '分类ID，物理外键 → lecture_category.id（2026-12-09 新增）',
  `location`      VARCHAR(100) NOT NULL               COMMENT '举办地点',
  `start_time`    DATETIME     NOT NULL               COMMENT '开始时间（报名开放判定依赖它）',
  `end_time`      DATETIME     NOT NULL               COMMENT '结束时间',
  `capacity`      INT          NOT NULL DEFAULT 0     COMMENT '名额：0 或 <0 表示不限',
  `status`        INT          NOT NULL DEFAULT 0     COMMENT '讲座状态 int code：0草稿 1已发布 2已截止 3进行中 4已结束 5已归档',
  `sign_code`     VARCHAR(32)  DEFAULT NULL           COMMENT '签到码，PUBLISHED 时生成，未发布为 NULL',
  `cover_url`     VARCHAR(255) DEFAULT NULL           COMMENT '封面图 URL',
  `description`   TEXT                                COMMENT '讲座简介',
  `deleted`       TINYINT      NOT NULL DEFAULT 0     COMMENT '逻辑删除：0 正常 1 已删除',
  `create_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status_start` (`status`, `start_time`),
  KEY `idx_start_time` (`start_time`),
  KEY `idx_organizer` (`organizer_id`),
  KEY `idx_sign_code` (`sign_code`),
  -- 分类筛选：WHERE category_id = ? AND status = ? ORDER BY start_time DESC
  -- 单列索引即可，配合 idx_status_start 由优化器选择；造数后按 EXPLAIN 再定是否合并成联合索引
  KEY `idx_category` (`category_id`),
  -- 域内物理外键：分类被逻辑删除时不触发（deleted 只是标记），
  -- 仅当真的 DELETE 分类行时把 lecture.category_id 置 NULL，避免讲座失去主体
  CONSTRAINT `fk_lecture_category`
    FOREIGN KEY (`category_id`) REFERENCES `lecture_category` (`id`)
    ON DELETE SET NULL ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='讲座（发布/状态流转）';
