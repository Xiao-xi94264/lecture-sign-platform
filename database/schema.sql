-- ============================================================
-- schema.sql —— 建表总装文件（owner: lqk 总装，内容来自 modules/）
-- ============================================================
--
-- 【这个文件是拼出来的，不要手改】
--
-- modules/ 下三份分片各自独立编写，避免三人同时改同一个文件冲突：
--   modules/01_zjx_user_lecture.sql        账号权限 + 讲座
--   modules/02_lhg_registration.sql        报名 + 状态日志
--   modules/03_lqk_checkin_feedback.sql    签到 + 评价
--
-- 总装命令（在项目根目录执行，Linux/Git Bash）：
--   cat database/modules/01_zjx_user_lecture.sql \
--       database/modules/02_lhg_registration.sql \
--       database/modules/03_lqk_checkin_feedback.sql > database/schema.sql
--
-- 顺序不能换：03 依赖 02 的 registration，02 依赖 01 的 lecture 和 sys_user。
--
-- 【导入方式】
--   先建库（库名混合大小写，注意写法一致）：
--     CREATE DATABASE IF NOT EXISTS LectureSignPlatform
--       DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
--   再导入（库名由命令行指定，SQL 内不写 USE）：
--     mysql -h127.0.0.1 -P3306 -ulsp -p LectureSignPlatform < database/schema.sql
--     mysql -h127.0.0.1 -P3306 -ulsp -p LectureSignPlatform < database/seed.sql
-- ============================================================

-- ↓↓↓ 以下内容由 modules/ 三份分片拼接生成，M1 阶段填充 ↓↓↓

-- ============================================================
-- 【必须保留这一行，重新总装时不要丢】强制连接使用 utf8mb4。
-- docker-entrypoint-initdb.d 里的脚本由 mysql 客户端执行，若客户端默认字符集是 latin1，
-- 文件中的中文（如 sys_user.real_name）会以「UTF-8 字节被当作 Latin-1」的方式
-- 双重编码入库，之后 JDBC 读出来就是 ç³»ç»Ÿç®¡çå‘˜ 这类乱码，
-- 且 HEX() 呈现 C3A7C2B3C2BB 的特征（正确值应为 E7B3BBE7BB9F...）。
-- 2026-12-07 实测踩过：总装时漏掉此行，容器重建后中文全部损坏。
-- ============================================================
SET NAMES utf8mb4;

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
-- 【跨表关系】一律逻辑关联，不建物理外键，与 02/03 分片口径一致。
-- ============================================================

-- 反序删除，保证本分片可重复执行（无物理外键，顺序只为习惯）
DROP TABLE IF EXISTS `lecture`;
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
  KEY `idx_sign_code` (`sign_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='讲座（发布/状态流转）';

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
  KEY `idx_status_applied` (`status`, `applied_at`)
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
  KEY `idx_create_time` (`create_time`)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '报名状态流转日志（状态机统一写入）';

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
-- 签到核销记录：一条有效报名记录对应一条签到记录（uk_registration）
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS checkin_record (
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
CREATE TABLE IF NOT EXISTS feedback (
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
