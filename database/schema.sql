-- ============================================================
-- schema.sql —— 建表总装文件（owner: lqk 总装，内容来自 modules/）
-- ============================================================
--
-- 【这个文件是拼出来的，不要手改】
--
-- modules/ 下各份分片独立编写，避免三人同时改同一个文件冲突：
--   modules/01_zjx_user_lecture.sql        账号权限 + 讲座分类 + 讲座
--   modules/02_lhg_registration.sql        报名 + 状态日志
--   modules/03_lqk_checkin_feedback.sql    签到 + 评价
--   modules/04_zjx_audit_notify.sql        登录日志 + 操作日志 + 通知 + 资料
--   modules/05_venue_seat_route.sql        场地 + 座位 + 路线
--   modules/06_role_query_venue_expand.sql 角色/检索/场地扩展字段
--   modules/07_bigdata_metadata.sql        大数据量讲座元数据补充字段
--   modules/08_db_features.sql             binlog/触发器实验用辅助对象
--   modules/09_password_reset.sql          忘记密码申请单
--
-- 总装命令（在项目根目录执行，Linux/Git Bash）：
--   cat database/modules/01_zjx_user_lecture.sql \
--       database/modules/02_lhg_registration.sql \
--       database/modules/03_lqk_checkin_feedback.sql \
--       database/modules/04_zjx_audit_notify.sql \
--       database/modules/05_venue_seat_route.sql \
--       database/modules/06_role_query_venue_expand.sql \
--       database/modules/07_bigdata_metadata.sql \
--       database/modules/08_db_features.sql \
--       database/modules/09_password_reset.sql > database/schema.sql
--
-- 顺序不能换：02 依赖 01 的 lecture / sys_user，03 依赖 02 的 registration，
-- 04 依赖 01 的 sys_user / lecture。04 必须最后（除 05~09 外），因为它引用的 lecture 在 01 里
-- 是 DROP + CREATE 重建的。
--
-- 共 16 张表：
--   sys_role / sys_user / lecture_category / lecture（01）
--   registration / status_log（02）
--   checkin_record / feedback（03）
--   login_log / operation_log / notification / lecture_material（04）
--   venue / venue_seat / venue_route（05）
--   password_reset_request（09，2026-12-18 补入总装：此前只在 modules/09 里，
--   导致空库跑完 schema 后忘记密码接口报表不存在）
--
-- 【导入方式】
--   先建库（统一用 ctts_g12，与 compose / K8s 一致；本地开发库若沿用旧名 lecturesignplatform 也可）：
--     CREATE DATABASE IF NOT EXISTS ctts_g12
--       DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
--   再导入（库名由命令行指定，SQL 内不写 USE）：
--     mysql -h127.0.0.1 -P3306 -ulsp -p ctts_g12 < database/schema.sql
--     mysql -h127.0.0.1 -P3306 -ulsp -p ctts_g12 < database/seed.sql
-- ============================================================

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
  COMMENT = '报名状态流转日志（状态机统一写入）';-- ============================================================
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

-- ============================================================
-- 以下由 database/modules/05_venue_seat_route.sql 拼接（2026-12-10 新增）
-- 总装命令追加：
--   cat database/modules/05_venue_seat_route.sql >> database/schema.sql
-- ============================================================

-- =============================================================
-- 05_venue_seat_route.sql
-- 域：场地 / 座位 / 安全路线（本次新增）
-- 表：venue、venue_seat、venue_route，并给 lecture / registration 加列
-- 约定与全组一致：BIGINT 主键 + 雪花、DATETIME、deleted 逻辑删除、utf8mb4_0900_ai_ci
-- 本文件不写 CREATE DATABASE / USE，库名由命令行指定
-- =============================================================

-- -------------------------------------------------------------
-- 场地：教室 / 讲堂 / 报告厅
-- capacity 是"可容纳人数"，grid_rows × grid_cols 是座位图的物理排布。
-- 两者可以不等：报告厅可能只有部分座位参与线上选座（grid 表示可选区）。
-- -------------------------------------------------------------
CREATE TABLE `venue` (
  `id`          BIGINT       NOT NULL                   COMMENT '主键（雪花；seed 用 1001~1003）',
  `name`        VARCHAR(80)  NOT NULL                   COMMENT '场地名称，如「明德楼 A301」',
  `building`    VARCHAR(50)  NOT NULL                   COMMENT '楼栋',
  `floor`       INT          NOT NULL DEFAULT 1         COMMENT '楼层',
  `room_no`     VARCHAR(20)  NOT NULL                   COMMENT '房间号',
  `type`        TINYINT      NOT NULL DEFAULT 1         COMMENT '1 教室 2 讲堂 3 报告厅',
  `capacity`    INT          NOT NULL                   COMMENT '可容纳人数',
  `grid_rows`   INT          NOT NULL DEFAULT 6         COMMENT '座位图行数',
  `grid_cols`   INT          NOT NULL DEFAULT 10        COMMENT '座位图列数',
  `facilities`  VARCHAR(200) DEFAULT NULL               COMMENT '设施：投影/音响/话筒/无障碍通道等，逗号分隔',
  `status`      TINYINT      NOT NULL DEFAULT 1         COMMENT '1 空闲可用 2 使用中 3 检修中（仅管理员可改）',
  `deleted`     TINYINT      NOT NULL DEFAULT 0         COMMENT '逻辑删除：0 正常 1 已删除',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_status_capacity` (`status`, `capacity`),
  KEY `idx_type` (`type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='场地（教室/讲堂/报告厅）';

-- -------------------------------------------------------------
-- 座位：按 venue 的 grid_rows × grid_cols 生成，seat_no 形如 A1 / B12
-- zone 由行号推导：前 1/3 前区、中 1/3 中区、后 1/3 后区
-- 唯一键 venue_id + seat_no：并发选座时数据库兜底，不会出现两个同号座位
-- -------------------------------------------------------------
CREATE TABLE `venue_seat` (
  `id`          BIGINT      NOT NULL                   COMMENT '主键（雪花）',
  `venue_id`    BIGINT      NOT NULL                   COMMENT '场地ID，物理外键 → venue.id',
  `seat_no`     VARCHAR(10) NOT NULL                   COMMENT '座位号，如 A1 / B12',
  `row_no`      INT         NOT NULL                   COMMENT '行号，从 1 开始',
  `col_no`      INT         NOT NULL                   COMMENT '列号，从 1 开始',
  `zone`        VARCHAR(10) NOT NULL DEFAULT '中区'    COMMENT '前区/中区/后区',
  `seat_type`   TINYINT     NOT NULL DEFAULT 1         COMMENT '1 普通 2 靠过道 3 无障碍',
  `status`      TINYINT     NOT NULL DEFAULT 1         COMMENT '1 可选 0 停用（是否已被某场讲座占用不存这里，由 registration.seat_no 按讲座实时算）',
  `create_time` DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_venue_seat` (`venue_id`, `seat_no`),
  KEY `idx_venue_row` (`venue_id`, `row_no`, `col_no`),
  CONSTRAINT `fk_seat_venue`
    FOREIGN KEY (`venue_id`) REFERENCES `venue` (`id`)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='场地座位（选座图）';

-- -------------------------------------------------------------
-- 安全路线：进出场、紧急疏散、洗手间
-- path_json 存示意图上的折线坐标，形如 "12,80;30,60;48,45"（画布 0~100 归一化坐标）
-- 前端用 SVG 直连这些点画路线，不依赖任何地图服务，离线可演示
-- -------------------------------------------------------------
CREATE TABLE `venue_route` (
  `id`          BIGINT       NOT NULL                  COMMENT '主键（雪花）',
  `venue_id`    BIGINT       NOT NULL                  COMMENT '场地ID，物理外键 → venue.id',
  `route_type`  VARCHAR(16)  NOT NULL                  COMMENT 'ENTRY 入场 / SEAT 入座 / EXIT 退场 / EMERGENCY 紧急疏散 / TOILET 洗手间',
  `name`        VARCHAR(60)  NOT NULL                  COMMENT '路线名称，如「A 门主入口 → 前区」',
  `direction`   VARCHAR(300) DEFAULT NULL              COMMENT '文字指引（给不看图的人）',
  `path_json`   VARCHAR(500) NOT NULL                  COMMENT '折线坐标 "x1,y1;x2,y2;..."，0~100 归一化',
  `color`       VARCHAR(16)  NOT NULL DEFAULT '#409EFF' COMMENT '路线颜色，区分不同类型',
  `sort`        INT          NOT NULL DEFAULT 0        COMMENT '同类路线排序',
  `status`      TINYINT      NOT NULL DEFAULT 1        COMMENT '1 启用 0 停用',
  `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_venue_type` (`venue_id`, `route_type`, `sort`),
  CONSTRAINT `fk_route_venue`
    FOREIGN KEY (`venue_id`) REFERENCES `venue` (`id`)
    ON DELETE CASCADE ON UPDATE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='场地安全进出与洗手间路线';

-- -------------------------------------------------------------
-- 讲座绑定场地：讲座发布时由主办方挑选教室/讲堂，容量以场地为准
-- 可空：历史讲座未绑定场地时退化为 lecture.location 文本
-- -------------------------------------------------------------
ALTER TABLE `lecture`
  ADD COLUMN `venue_id` BIGINT DEFAULT NULL COMMENT '场地ID，物理外键 → venue.id（2026-12-10 新增）' AFTER `location`,
  ADD KEY `idx_venue` (`venue_id`),
  ADD CONSTRAINT `fk_lecture_venue`
    FOREIGN KEY (`venue_id`) REFERENCES `venue` (`id`)
    ON DELETE SET NULL ON UPDATE CASCADE;

-- -------------------------------------------------------------
-- 报名单绑定座位：seat_no 为空表示"未选座"
-- seat_assign_type 记录来源：SELF 自选 / RANDOM 系统随机 / NULL 未分配
-- 唯一键 (lecture_id, seat_no)：同一场讲座一个座位只能有一个人，
--   并发选座时后到者直接撞键，比"先查再插"更可靠（MySQL 唯一索引允许多个 NULL）
-- -------------------------------------------------------------
ALTER TABLE `registration`
  ADD COLUMN `seat_no` VARCHAR(10) DEFAULT NULL COMMENT '座位号；NULL 表示未选座' AFTER `queue_no`,
  ADD COLUMN `seat_assign_type` VARCHAR(10) DEFAULT NULL COMMENT 'SELF 自选 / RANDOM 系统随机' AFTER `seat_no`,
  ADD UNIQUE KEY `uk_lecture_seat` (`lecture_id`, `seat_no`);

-- =====================================================================
-- 06 角色界面收敛 / 场地扩容 / 座位位置描述 / 按学号工号检索
-- owner: 本次改造
--
-- 解决四件事：
--   1) 工号字段：主办方与管理员需要"按工号查举办过的讲座"，sys_user 原来只有学号；
--   2) 场地位置描述：venue 增加 location_desc，用于列表里一句话说清"在哪"；
--   3) 座位位置描述：venue_seat 增加 position_desc，输出"A区12排13列"这种口语化坐标，
--      学生看座位号 A1 是看不出在第几排第几列的；
--   4) 场地容量区间从 15 人拉到 1500 人（见 seed/06），座位沿用懒生成，不预铺。
-- =====================================================================

-- ---------- 1. 工号 ----------
ALTER TABLE sys_user
    ADD COLUMN employee_no VARCHAR(30) NULL COMMENT '工号（主办方/管理员）' AFTER student_no;
ALTER TABLE sys_user
    ADD UNIQUE KEY uk_employee_no (employee_no);

-- ---------- 2. 场地位置描述 ----------
ALTER TABLE venue
    ADD COLUMN location_desc VARCHAR(200) NULL COMMENT '位置描述（楼栋+楼层+方位）' AFTER room_no;

-- ---------- 3. 座位位置描述 ----------
ALTER TABLE venue_seat
    ADD COLUMN position_desc VARCHAR(50) NULL COMMENT '位置描述 A区12排13列' AFTER col_no;

-- 历史座位回填：区域改成 A/B/C 三段（前段 A、中段 B、后段 C），与 position_desc 口径一致
UPDATE venue_seat s
    JOIN (SELECT venue_id, MAX(row_no) AS rows_total FROM venue_seat GROUP BY venue_id) t
    ON s.venue_id = t.venue_id
SET s.zone = CASE
        WHEN s.row_no <= t.rows_total / 3.0 THEN 'A'
        WHEN s.row_no <= t.rows_total * 2 / 3.0 THEN 'B'
        ELSE 'C'
    END;

UPDATE venue_seat
SET position_desc = CONCAT(zone, '区', row_no, '排', col_no, '列');

-- 已有三处场地的位置描述
UPDATE venue SET location_desc = '明德楼 A 座 3 层东侧，电梯口右转第 2 间' WHERE id = 1001;
UPDATE venue SET location_desc = '崇文楼 1 层中庭，正门进来直走到底' WHERE id = 1002;
UPDATE venue SET location_desc = '图书馆 1 层西北角，独立入口' WHERE id = 1003;

-- ---------- 4. 检索用索引 ----------
CREATE INDEX idx_reg_user ON registration (user_id);
CREATE INDEX idx_lecture_organizer ON lecture (organizer_id);

-- ============================================================
-- 09 忘记密码申请（2026-12-17 新增；2026-12-18 补入总装）
-- 补入原因：空库执行完 schema.sql 后 password_reset_request 不存在，
-- 忘记密码接口会直接报 1146 Table doesn't exist。
-- ============================================================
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