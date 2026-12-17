# LectureSignPlatform 数据库设计说明

> 对应评分项：**B1 需求与数据库设计（8 分）**。
> 本文档描述库表结构、索引设计与其支撑的查询，所有内容与 `database/modules/` 下的 DDL 一一对应，不写"计划中的设计"当既成事实。
> 主笔：lqk；`01`/`04` 分片与「7 表 → 12 表」的扩写由 zjx 完成、`02` 分片由 lhg 补充，表结构以 `database/modules/` 下分片 SQL 为准。
> 最近校订：2026-12-17（补入 `05` 场地/座位/路线、`09` 忘记密码申请，共 **16 张业务表**；数据量仍以 1,327,097 行造数实测值为准）。

## 0. 当前状态

| 分片 | 表 | 状态 |
|---|---|---|
| `01_zjx_user_lecture.sql` | `sys_role`、`sys_user`、`lecture_category`、`lecture` | ✅ 已定稿并入库 |
| `02_lhg_registration.sql` | `registration`、`status_log` | ✅ 已定稿并入库 |
| `03_lqk_checkin_feedback.sql` | `checkin_record`、`feedback` | ✅ 已定稿并入库 |
| `04_zjx_audit_notify.sql` | `login_log`、`operation_log`、`notification`、`lecture_material` | ✅ 2026-12-09 新增并入库 |
| `05_venue_seat_route.sql` | `venue`、`venue_seat`、`venue_route`（另给 `lecture` 加 `venue_id`、给 `registration` 加 `seat_no/seat_assign_type`） | ✅ 2026-12-10 新增并入库 |
| `06_role_query_venue_expand.sql` | 不改表，补 `venue_seat.position_desc`、索引与查询视图 | ✅ |
| `07_bigdata_metadata.sql` / `08_db_features.sql` | 造数元数据与数据库特性演示（`dl_a`/`dl_b`/`t_binlog_demo` 等） | ✅ 演示用，不属于业务表 |
| `09_password_reset.sql` | `password_reset_request` | ✅ 2026-12-17 新增并入库 |

**已建 16 张业务表**，总装顺序固定为 `01 → 09`（依赖关系见 `database/schema.sql` 头部注释）。第 3~13 节按表给出字段定义、索引与设计决策，第 15 节补 `05`/`09` 分片的四张新表。

**数据量（两层，不要混淆）**：

| 层次 | 用途 | 规模 |
|---|---|---|
| `seed.sql` 种子 | 演示环境与答辩现场，30 秒拉起 | 业务表合计约百行量级 |
| `data-gen/bulk-100w.sql` 造数 | 索引优化 / 深分页 / 主从复制实验 | 主要业务表合计 **1,327,097 行**（另有报名 142 万、签到 104 万等扩展批次） |

`sys_role` 为角色字典，按业务实际只有 3 条（学生 / 主办方 / 管理员），不硬凑假角色以免污染 `Role` 枚举与前端 `meta.roles`；老师要求的"每表 ≥10 条"由种子数据里的 `sys_user`（10 条）、`lecture`（10 条）、`registration`（12 条）承担。造数脚本**不挂进 initdb**（`compose.yaml` 刻意未挂载），否则"演示环境 30 秒起来"会变成"等 2 分钟"。

## 1. 全库统一约定

这七条对所有分片都成立，任何一条被破坏都会在合并或部署时出问题：

| # | 约定 | 原因 |
|---|---|---|
| 1 | 主键 `BIGINT`，值由应用层雪花算法生成（MyBatis-Plus `ASSIGN_ID`），**不写 `AUTO_INCREMENT`** | 分片建表时若有人用自增、有人用雪花，外键两侧类型策略不一致；且多实例部署下自增会冲突 |
| 2 | 时间统一 `DATETIME`，不用 `TIMESTAMP` | `TIMESTAMP` 受 `time_zone` 影响，容器与宿主机时区不一致时会出现 8 小时偏移 |
| 3 | 逻辑删除 `deleted TINYINT DEFAULT 0`，查询由 MyBatis-Plus `@TableLogic` 自动追加 `deleted = 0` | 业务侧永久删除讲座会连带破坏历史报名单的指向 |
| 4 | 引擎 `InnoDB`，字符集 `utf8mb4`，排序规则 `utf8mb4_0900_ai_ci` | `utf8mb3` 存不了 emoji；排序规则不统一会导致 JOIN 时索引失效 |
| 5 | **域内建物理外键，跨域只用逻辑关联 + 索引**（不是"一律不建"） | 物理外键要求父表先存在，跨域加外键会让"四份分片独立可执行"这一前提失效；但域内加外键是免费兜底，能挡住应用层漏判。另外逻辑删除与物理外键语义有冲突（父表 `deleted=1` 子表仍存在），所以域内外键统一用 `ON DELETE CASCADE / SET NULL` 处理真删，逻辑删除不触发外键 |
| 6 | `schema.sql` / `seed.sql` / 分片内部**不写 `USE`、不出现库名** | 库名 `LectureSignPlatform` 是混合大小写：Windows 的 MySQL 默认 `lower_case_table_names=1` 不敏感，Linux 容器为 `=0` 敏感。写死库名会在容器里报"Unknown database" |
| 7 | 每个分片开头按反序 `DROP TABLE IF EXISTS`，可重复执行 | M1 阶段需要反复重建验证，缺 Drop 就得手动清库 |

## 2. ER 图

```mermaid
erDiagram
    SYS_ROLE ||--o{ SYS_USER : "role_code 字典"
    LECTURE_CATEGORY ||--o{ LECTURE : "category_id 域内物理外键"
    SYS_USER ||--o{ LECTURE : "organizer_id 主办"
    SYS_USER ||--o{ REGISTRATION : "user_id 报名"
    LECTURE ||--o{ REGISTRATION : "lecture_id"
    REGISTRATION ||--o{ STATUS_LOG : "registration_id 流转日志"
    REGISTRATION ||--|| CHECKIN_RECORD : "一期最多一次签到"
    REGISTRATION ||--o| FEEDBACK : "一期最多一次评价"
    SYS_USER ||--o{ LOGIN_LOG : "user_id 登录审计"
    SYS_USER ||--o{ OPERATION_LOG : "operator_id 操作审计"
    SYS_USER ||--o{ NOTIFICATION : "user_id 接收人"
    LECTURE ||--o{ NOTIFICATION : "lecture_id"
    LECTURE ||--o{ LECTURE_MATERIAL : "lecture_id"

    SYS_ROLE {
        BIGINT id PK
        INT role_code UK "1学生 2主办方 3管理员"
        VARCHAR role_name
    }
    SYS_USER {
        BIGINT id PK
        VARCHAR username UK
        VARCHAR password "BCrypt 密文"
        INT role_code "单角色"
        VARCHAR student_no UK "学生必填，可为 NULL"
        TINYINT status "1启用 0禁用"
    }
    LECTURE_CATEGORY {
        BIGINT id PK
        VARCHAR code UK "ACADEMIC/CAREER/..."
        VARCHAR name
        INT sort_no
    }
    LECTURE {
        BIGINT id PK
        BIGINT organizer_id FK "逻辑关联 sys_user.id"
        BIGINT category_id FK "物理外键 → lecture_category.id"
        DATETIME start_time
        DATETIME end_time
        INT capacity "0 或 <0 = 不限"
        INT status "0~5 见 LectureStatus"
        VARCHAR sign_code "发布时生成"
    }
    REGISTRATION {
        BIGINT id PK
        BIGINT lecture_id FK
        BIGINT user_id FK
        VARCHAR status "8 态枚举名"
        INT queue_no "候补序号，1 为队首"
        DATETIME applied_at
    }
    STATUS_LOG {
        BIGINT id PK
        BIGINT registration_id FK
        VARCHAR from_status
        VARCHAR to_status
        VARCHAR operator_type "USER/ADMIN/SYSTEM"
    }
    CHECKIN_RECORD {
        BIGINT id PK
        BIGINT registration_id FK
        BIGINT lecture_id FK "冗余按场统计"
        VARCHAR checkin_code
        DATETIME checkin_time
        TINYINT checkin_method
        BIGINT operator_id
    }
    FEEDBACK {
        BIGINT id PK
        BIGINT registration_id FK
        BIGINT lecture_id FK "冗余按场统计"
        TINYINT score "1~5"
        VARCHAR content
        TINYINT anonymous
    }
    LOGIN_LOG {
        BIGINT id PK
        BIGINT user_id FK "账号不存在时为 NULL"
        VARCHAR username "冗余，防改名"
        VARCHAR login_ip
        TINYINT success
        DATETIME login_time
    }
    OPERATION_LOG {
        BIGINT id PK
        BIGINT operator_id FK
        VARCHAR operator_name "冗余，防改名"
        VARCHAR module
        VARCHAR action
        BIGINT target_id
    }
    NOTIFICATION {
        BIGINT id PK
        BIGINT user_id FK
        VARCHAR title
        TINYINT type "1转正 2变更 3公告 4提醒"
        BIGINT lecture_id FK
        BIGINT registration_id "跨域逻辑外键"
        TINYINT read_flag
    }
    LECTURE_MATERIAL {
        BIGINT id PK
        BIGINT lecture_id FK
        VARCHAR name
        TINYINT type "1PPT 2录播 3文档 4外链"
        VARCHAR url
        TINYINT visible_after_checkin
    }
```

文字版关系（便于 docx 排版与口头讲解）：

```
sys_role 1 ──< sys_user        role_code 逻辑关联（多对一，字典表）
lecture_category 1 ──< lecture category_id：域内物理外键，删分类时置 NULL
sys_user 1 ──< lecture         organizer_id：一个主办方创建多场讲座
sys_user 1 ──< registration    user_id：一个学生有多条报名
lecture  1 ──< registration    lecture_id：一场讲座有多条报名
registration 1 ──< status_log  registration_id：一张报名单有多条流转记录
registration 1 ──1 checkin_record（一对一）
registration 1 ──0|1 feedback（一对零或一，未听讲/未评价为空）
sys_user 1 ──< login_log       user_id：审计，物理外键 ON DELETE SET NULL
sys_user 1 ──< operation_log   operator_id：审计，物理外键 ON DELETE SET NULL
sys_user 1 ──< notification    user_id：物理外键 ON DELETE CASCADE
lecture  1 ──< notification    lecture_id：物理外键 ON DELETE CASCADE
lecture  1 ──< lecture_material lecture_id：物理外键 ON DELETE CASCADE
```

**注意 `status_log` 与 `registration` 是一对多而不是一对一**：一张报名单会经历 `WAITLISTED → REGISTERED → CHECKED_IN → ATTENDED → EVALUATED → ARCHIVED` 多次流转，每次都要留痕，这是 B4 评分项"每次流转都有记录"的落点。

**外键策略的分界线（ADR-0002）**：不是"一律不建外键"，而是按域划分——

| 位置 | 策略 | 例子 |
|---|---|---|
| 同一分片内（域内） | **建物理外键** | `lecture.category_id → lecture_category.id`；`notification.user_id → sys_user.id` |
| 跨分片（跨域） | 只建逻辑关联 + 索引 | `registration.lecture_id → lecture.id`；`notification.registration_id → registration.id` |
| 统计域读跨域数据 | 只读 JOIN，不建约束（ADR-0003） | `stats` 模块的聚合查询 |

理由是：物理外键要求父表先存在，跨域加外键会让"四份分片独立可执行"这一前提失效；而域内加外键是免费的兜底，能挡住应用层的漏判。详细论证见 `docs/adr/0002-外键域内物理跨域逻辑.md`。

## 3. `sys_role` —— 角色字典

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键；seed 用手写 1/2/3 |
| `role_code` | INT | NOT NULL | — | 角色码，与 `common.enums.Role` 的 `@EnumValue` 对齐 |
| `role_name` | VARCHAR(32) | NOT NULL | — | 学生 / 主办方 / 管理员 |
| `description` | VARCHAR(200) | NULL | NULL | 权限边界说明 |
| `deleted` / `create_time` / `update_time` | — | — | — | 公共字段 |

索引：`PRIMARY(id)`、`UNIQUE uk_role_code(role_code)`。

**设计决策：`sys_user` 用单角色 `role_code`，不建 `sys_user_role` 关联表。**
本项目的三种身份互斥（学生不会同时是管理员），一个学生也只会报自己的名。用关联表会引入"同一用户多角色时以哪个为准"的歧义，且每次鉴权多一次 JOIN。如果将来真出现"既是主办方又是管理员"的需求，再拆表也不迟——单角色字段可以平滑迁出。

## 4. `sys_user` —— 平台用户

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键；seed 用 1001~1010 |
| `username` | VARCHAR(50) | NOT NULL | — | 登录名，唯一 |
| `password` | VARCHAR(100) | NOT NULL | — | BCrypt 密文（`$2a$10$` 开头，60 字符）；**任何查询接口都不返回该字段** |
| `real_name` | VARCHAR(50) | NOT NULL | — | 真实姓名 |
| `role_code` | INT | NOT NULL | 1 | 单角色，见 3 节 |
| `student_no` | VARCHAR(20) | NULL | NULL | 学号；学生必填，教师/管理员为 NULL |
| `college` | VARCHAR(100) | NULL | NULL | 学院 |
| `class_name` | VARCHAR(50) | NULL | NULL | 班级 |
| `phone` | VARCHAR(20) | NULL | NULL | 手机号 |
| `email` | VARCHAR(100) | NULL | NULL | 邮箱 |
| `avatar` | VARCHAR(255) | NULL | NULL | 头像 URL |
| `status` | TINYINT | NOT NULL | 1 | 1 启用 / 0 禁用；登录时校验 |
| `last_login_time` | DATETIME | NULL | NULL | 最近登录时间 |
| `deleted` / `create_time` / `update_time` | — | — | — | 公共字段 |

索引：`PRIMARY(id)`、`UNIQUE uk_username(username)`、`UNIQUE uk_student_no(student_no)`、`KEY idx_role_code(role_code)`。

**三个容易踩的点，写在这里避免以后有人"顺手优化"掉：**

1. **两个唯一键都不包含 `deleted`。** 逻辑删除后用户名与学号不可复用——否则一个已注销的 `stu2024001` 被别人注册走，历史报名单上的姓名与学号会指向错误的人，这种数据错乱在统计与归档时无法修复。
2. **`student_no` 是"可空唯一"**。MySQL 的唯一索引允许多行 `NULL`，所以主办方与管理员可以不填学号而不互相冲突。
3. **注册查重必须绕开 `deleted = 0` 过滤**，用 `UserMapper` 里的手写 `count`（`SELECT COUNT(*) ... WHERE username = ?`，不带 `deleted` 条件）。若直接用 MyBatis-Plus 的 `selectCount`，逻辑删除的记录会被过滤掉、判定为"不存在"，随后 `INSERT` 撞唯一键抛 `DuplicateKeyException`，接口返回 500 而不是"用户名已存在"。

## 5. `lecture` —— 讲座

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键；seed 用 2001~2010 |
| `title` | VARCHAR(100) | NOT NULL | — | 标题 |
| `speaker` | VARCHAR(50) | NOT NULL | — | 主讲人姓名 |
| `speaker_title` | VARCHAR(50) | NULL | NULL | 头衔（教授 / CTO 等） |
| `organizer_id` | BIGINT | NOT NULL | — | 主办方，逻辑关联 `sys_user.id` |
| `location` | VARCHAR(100) | NOT NULL | — | 地点 |
| `start_time` | DATETIME | NOT NULL | — | 开始时间；**报名开放判定依赖它** |
| `end_time` | DATETIME | NOT NULL | — | 结束时间 |
| `capacity` | INT | NOT NULL | 0 | 名额；**0 或 <0 表示不限** |
| `status` | INT | NOT NULL | 0 | 状态码 0~5 |
| `sign_code` | VARCHAR(32) | NULL | NULL | 签到码，发布时生成；未发布为 NULL |
| `cover_url` | VARCHAR(255) | NULL | NULL | 封面 URL |
| `description` | TEXT | NULL | NULL | 简介（≤2000 字，Service 层校验） |
| `deleted` / `create_time` / `update_time` | — | — | — | 公共字段 |

索引与它们支撑的查询：

| 索引 | 字段 | 支撑的查询 |
|---|---|---|
| `idx_status_start` | (`status`, `start_time`) | 讲座列表按状态过滤 + 按开始时间区间筛（学生只看已发布及以后） |
| `idx_start_time` | (`start_time`) | 列表默认按开始时间排序、报名域判断"是否已到开始时间" |
| `idx_organizer` | (`organizer_id`) | "我创建的讲座"、`organizerId` 过滤 |
| `idx_sign_code` | (`sign_code`) | 签到核销按码反查讲座（**不设唯一键**，原因见下） |

**设计决策：**

- **`status` 存 int code，不是枚举名字符串。** 状态流转的合法集合由 `LectureStateMachine` 定义，用数字便于区间比较与按序展示；code 值即对外契约（`PATCH /lectures/{id}/status` 传的就是它），**已入库的 0~5 不得重排**，新增状态只能往后追加。注意这与 `registration.status` 存枚举名字符串是**有意的差异**：报名单的状态要直接进 `status_log` 做时间线展示，字符串让 `SELECT` 出来就能读；讲座状态则要参与流转判断与排序。两处口径不同必须在答辩时说清楚，否则会被问"为什么不统一"。
- **`capacity` 默认 0，且 0 与负数都表示不限。** 用 `NULL` 表示不限会让"剩余名额 = capacity - 已报名数"这个计算到处要判空，0 则可以直接参与运算后再单独判一次"是否有限"。
- **`sign_code` 只建普通索引。** 生成策略是"`LS` + 6 位随机字符"，碰撞时退化为 `LS` + 讲座 id 后 6 位，因此理论上可能出现两条历史讲座同码（不同年份的活动）。加唯一键会让"撞码退化"这条兜底路径直接抛异常，反而更脆。核销时按码取**当前状态为进行中/已发布**的那一场，业务上不会歧义。
- **`description` 用 `TEXT` 而不是 `VARCHAR(2000)`。** `VARCHAR` 的长度限制在"字符数"与"字节数"之间容易混淆（`utf8mb4` 下 2000 字最多 8000 字节），`TEXT` 没有这个歧义；字数上限交给 DTO 的 `@Size(max = 2000)`。

## 6. `registration` / `status_log` —— 报名与流转日志

### 6.1 `registration`

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键 |
| `lecture_id` | BIGINT | NOT NULL | — | 逻辑关联 `lecture.id` |
| `user_id` | BIGINT | NOT NULL | — | 逻辑关联 `sys_user.id` |
| `status` | VARCHAR(20) | NOT NULL | 'REGISTERED' | 8 态枚举名 |
| `queue_no` | INT | NULL | NULL | 候补序号，仅 `WAITLISTED` 有值，1 为队首；转正后置 NULL |
| `applied_at` | DATETIME | NOT NULL | — | 报名时间；候补排序与未签到判定的基准 |
| `approved_by` | BIGINT | NULL | NULL | 审核人 |
| `approved_at` | DATETIME | NULL | NULL | 审核时间 |
| `remark` | VARCHAR(200) | NULL | NULL | 取消原因 / 未签到说明 / 转正原因 |
| `deleted` / `create_time` / `update_time` | — | — | — | 公共字段 |

索引与支撑的查询：

| 索引 | 字段 | 支撑的查询 |
|---|---|---|
| `uk_lecture_user` | UNIQUE(`lecture_id`, `user_id`) | **同一讲座同一用户只能有一条记录**，也是并发重复报名的最终防线 |
| `idx_user_status_applied` | (`user_id`, `status`, `applied_at`) | "我的报名"按状态过滤 + 时间倒序 |
| `idx_lecture_status_queue` | (`lecture_id`, `status`, `queue_no`) | 候补队列按队号正序、某讲座报名名单 |
| `idx_status_applied` | (`status`, `applied_at`) | 定时任务扫描 `NO_SHOW` 候选 |

**关键决策：`uk_lecture_user` 唯一键与"取消后重新报名"并存的方式。**
取消不新插一条记录，而是把原记录从 `CANCELLED` 复活（由 `RegistrationStateMachine` 处理）。因此唯一键永远不会和逻辑删除冲突，也不会出现"同一个人同一场讲座两条报名单导致名额统计翻倍"。

**名额并发控制不靠唯一键，靠条件更新 + 行锁**：报名时先 `SELECT ... FOR UPDATE` 锁讲座行再数已占名额（`countOccupiedForUpdate`），保证 `capacity=5` 时并发 20 个请求只有 5 条 `REGISTERED`、其余按 `queue_no` 排队且不重号。唯一键只兜"同一个人重复点两次"。

### 6.2 `status_log`

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键 |
| `registration_id` | BIGINT | NOT NULL | — | 逻辑关联 `registration.id` |
| `from_status` | VARCHAR(20) | NULL | NULL | 变更前状态；首次报名为 NULL |
| `to_status` | VARCHAR(20) | NOT NULL | — | 变更后状态 |
| `operator_id` | BIGINT | NULL | NULL | 操作人；定时任务为 NULL |
| `operator_type` | VARCHAR(20) | NOT NULL | 'USER' | USER / ADMIN / SYSTEM |
| `remark` | VARCHAR(200) | NULL | NULL | 流转说明 |
| `deleted` / `create_time` | — | — | — | **注意：没有 `update_time`** |

索引：`idx_registration_time(registration_id, create_time)`、`idx_create_time(create_time)`。

**这张表没有 `update_time` 是刻意的**——它只追加、从不修改。把"日志不可变"写进表结构，比写在文档里更有效。同理，`registration.status` 的每一次变更都必须由 `RegistrationStateMachine.transit()` 统一下手并写入本表，`auth` / `lecture` / `checkin` 三个域禁止直接 `UPDATE registration`，否则时间线会出现断点。

## 7. `checkin_record` / `feedback` —— 签到核销与评价（lqk 域）

### 7.1 `checkin_record` 签到核销记录

记录学生在现场完成签到核销的凭证。一条有效报名记录对应一条签到记录，是到场率统计的签到侧数据源。

**字段定义**

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | 否 | — | 主键，雪花算法生成 |
| `registration_id` | BIGINT | 否 | — | 报名记录 ID，关联 `registration.id`，**核心关联键** |
| `lecture_id` | BIGINT | 否 | — | 讲座 ID（冗余，按讲座统计 / 列表展示用） |
| `checkin_code` | VARCHAR(32) | 是 | NULL | 本次核销使用的签到码（审计留存；自助签到可为空） |
| `checkin_time` | DATETIME | 否 | — | 签到时间 |
| `checkin_method` | TINYINT | 否 | `1` | 签到方式：`1` 自助签到 / `2` 主讲人手动核销 / `3` 批量核销 |
| `operator_id` | BIGINT | 是 | NULL | 核销操作人 ID（主讲人 / 管理员）；学生自助签到时为空 |
| `create_time` | DATETIME | 否 | `CURRENT_TIMESTAMP` | 创建时间，MP 自动填充 |
| `update_time` | DATETIME | 否 | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | 更新时间，MP 自动填充 |
| `deleted` | TINYINT | 否 | `0` | 逻辑删除：0 正常 / 1 已删除 |

**索引与约束**

| 名 | 类型 | 字段 | 作用 |
|---|---|---|---|
| `PRIMARY` | 主键 | `(id)` | 主键 |
| `uk_registration` | 唯一索引 | `(registration_id, deleted)` | 同一报名记录只能签到一次；组合 `deleted` 以兼容逻辑删除 |
| `idx_lecture` | 普通索引 | `(lecture_id)` | 按讲座维度查询、聚合签到数 |
| `idx_checkin_time` | 普通索引 | `(checkin_time)` | 按时间范围统计到场率、签到时段分布 |

**设计要点**

- 关联键选 `registration_id` 而不是 `user_id + lecture_id`：报名规则若调整，只需维护报名单一处，签到记录不必跟着改。
- `lecture_id` 为冗余列：统计页按讲座聚合签到数时直接走 `idx_lecture`，省去回联 `registration`。
- `checkin_method` 区分三种核销渠道，`operator_id` 仅在手动 / 批量核销时记录操作人，便于审计追责。

### 7.2 `feedback` 讲座评价

记录已听讲学生对某场讲座的评分与评语。一条有效报名记录对应一条评价，是讲座平均分、评分分布统计的数据源。

**字段定义**

| 字段名 | 类型 | 可空 | 默认值 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | 否 | — | 主键，雪花算法生成 |
| `registration_id` | BIGINT | 否 | — | 报名记录 ID，关联 `registration.id`，**核心关联键** |
| `lecture_id` | BIGINT | 否 | — | 讲座 ID（冗余，按讲座算均分 / 列表用） |
| `score` | TINYINT | 否 | — | 评分，取值 `1` ~ `5`，受 CHECK 约束限制 |
| `content` | VARCHAR(500) | 是 | NULL | 评语，可空（允许只打分不写评语） |
| `anonymous` | TINYINT | 否 | `0` | 是否匿名：`0` 否 / `1` 是；匿名时列表不展示评价人 |
| `create_time` | DATETIME | 否 | `CURRENT_TIMESTAMP` | 创建时间，MP 自动填充 |
| `update_time` | DATETIME | 否 | `CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP` | 更新时间，MP 自动填充 |
| `deleted` | TINYINT | 否 | `0` | 逻辑删除：0 正常 / 1 已删除 |

**索引与约束**

| 名 | 类型 | 字段 | 作用 |
|---|---|---|---|
| `PRIMARY` | 主键 | `(id)` | 主键 |
| `uk_registration` | 唯一索引 | `(registration_id, deleted)` | 一条报名记录只能提交一条评价；组合 `deleted` 兼容逻辑删除 |
| `idx_lecture` | 普通索引 | `(lecture_id)` | 按讲座聚合平均分、评分分布、评价列表 |
| `chk_feedback_score` | CHECK 约束 | `score BETWEEN 1 AND 5` | 数据库层兜底评分范围，统计平均分依赖此区间 |

**设计要点**

- 评分范围在数据库层用 CHECK 约束兜底，Service 层再做一次校验；超出 `1~5` 的值在入库阶段即被拦截。
- `anonymous` 仅影响前端列表是否展示评价人，不影响评分聚合；后端返回评价列表时需按匿名标记决定是否带出评价人信息。
- `content` 长度上限 500，允许为空，对应"只打分不写评语"的场景。

## 8. `lecture_category` —— 讲座分类字典

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键；seed 用手写 2101~2106 |
| `code` | VARCHAR(32) | NOT NULL | — | 分类编码，唯一；限 `^[A-Z][A-Z0-9_]*$` |
| `name` | VARCHAR(50) | NOT NULL | — | 分类名称，前端下拉展示 |
| `sort_no` | INT | NOT NULL | 0 | 排序号，越小越靠前 |
| `deleted` / `create_time` / `update_time` | — | — | — | 公共字段 |

索引：`PRIMARY(id)`、`UNIQUE uk_code(code)`、`KEY idx_sort_no(sort_no)`。种子 6 条：学术 / 就业创业 / 校园文化 / 技术分享 / 生活健康 / 其他。

**这张表是 2026-12-09 补的，补的理由值得说清楚**：此前 `lecture` 没有分类字段，第 12 张表只有 DDL 而没有真实读写它的接口，答辩时会被问"这张表是不是凑数的"。补完之后它有完整的四接口（列表 / 新增 / 修改 / 删除）＋ 讲座列表的分类筛选 ＋ 讲座表单的分类下拉，接口总数 33 → 37。

**三个设计决策：**

1. **`code` 一旦创建不可修改。** `CategoryUpdateDTO` 刻意**只含 `name` 与 `sortNo`，没有 `code` 字段**——`code` 是前端与报表里使用的稳定标识，改名会让已有的筛选条件与统计口径失效。要新增分类只能新建，不能"改名顶替"。
2. **删除前必须校验是否被引用。** `CategoryServiceImpl.delete()` 先 `selectCount(lecture.category_id = ?)`，有引用就直接返回 `CATEGORY_IN_USE(11006)`，而不是让物理外键抛 `ER_ROW_IS_REFERENCED_2` 变成 500。外键是兜底，不是用户可见的错误来源。
3. **`categoryId = 0` 是哨兵值。** 因为 `null` 在 `PATCH` 语义里已经被"不修改该字段"占用，所以用 `0` 表示"未分类"：查询时翻译成 `category_id IS NULL`（筛出未分类讲座），更新时翻译成 `SET category_id = NULL`（清空分类）。一个值同时服务两个语义，避免了再造一个 `clearCategory` 布尔参数。

`lecture.category_id` 是本项目**唯一一处给核心业务表加的物理外键**：分类与讲座同属 01 分片（同域），加外键不影响分片可独立执行；且 `ON DELETE SET NULL` 保证真删分类时讲座不会指向不存在的分类。

## 9. `login_log` / `operation_log` —— 两套审计日志

### 9.1 `login_log` 登录日志（40 万行，造数主力表）

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键（雪花） |
| `user_id` | BIGINT | NULL | NULL | 登录用户；**账号不存在时为 NULL**（此时无主体可指） |
| `username` | VARCHAR(50) | NOT NULL | — | 登录名冗余，见下 |
| `login_ip` | VARCHAR(45) | NOT NULL | — | 客户端 IP，45 位兼容 IPv6 |
| `user_agent` | VARCHAR(255) | NULL | NULL | UA，超长截断 |
| `login_type` | TINYINT | NOT NULL | 1 | 1 账号密码 / 2 Token 续期 / 3 主动登出 |
| `success` | TINYINT | NOT NULL | 1 | 1 成功 / 0 失败 |
| `fail_reason` | VARCHAR(100) | NULL | NULL | 密码错误 / 账号禁用 / 账号不存在 |
| `login_time` | DATETIME | NOT NULL | `CURRENT_TIMESTAMP` | 业务时间，区间查询基准 |
| `create_time` | DATETIME | NOT NULL | `CURRENT_TIMESTAMP` | 入库时间 |

索引与支撑的查询（三条，一一对应）：

| 索引 | 支撑的查询 | 实测 |
|---|---|---|
| `idx_user_time(user_id, login_time)` | 我的登录记录 / 管理员查指定用户最近 N 次 | 见 evidence/01 场景 7 |
| `idx_login_time(login_time)` | 按时间段统计登录量（折线图） | — |
| `idx_username_success_time(username, success, login_time)` | 暴力破解检测：连续失败 | — |

**设计决策：**

- **没有 `deleted`，也没有 `update_time`。** 审计日志是只追加的。一条能被"修改"或"逻辑删除"的审计日志，在合规意义上是无效证据。为了把这条约束写进数据库而不是只写在文档里，加了两个触发器 `trg_login_log_no_update` / `trg_login_log_no_delete`，UPDATE 或 DELETE 直接被 `SIGNAL` 拦下（见 `database/triggers/01_audit_and_capacity.sql`，验证见 `database/evidence/03-constraints`）。
- **`username` 冗余存字符串，不只存 `user_id`。** 用户被逻辑删除、或被改了真实姓名之后，审计记录必须仍能回答"当时是谁登录的"。这会违反 3NF，是**有意为之的反范式**，答辩要主动讲。同理 `user_id` 用 `ON DELETE SET NULL` 而非 CASCADE：删用户不能连带删掉审计历史。
- **作为性能载体**：本表是全库最大的表（造数后 40 万行），evidence/01 场景 8 用它演示"覆盖索引"——把 `SELECT username, success, login_time` 全部收进 `idx_username_success_time`，实测 689ms → 0.864ms，行数从扫全表变成只取索引。

### 9.2 `operation_log` 操作日志（1 万行）

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键 |
| `operator_id` | BIGINT | NULL | NULL | 操作人；定时任务 / 系统动作写 NULL |
| `operator_name` | VARCHAR(50) | NOT NULL | — | 操作人姓名冗余（理由同上） |
| `module` | VARCHAR(32) | NOT NULL | — | USER / LECTURE / REGISTRATION / CHECKIN / FEEDBACK |
| `action` | VARCHAR(64) | NOT NULL | — | DISABLE_USER / FORCE_CANCEL / CLOSE_LECTURE / ARCHIVE_LECTURE |
| `target_type` | VARCHAR(32) | NULL | NULL | 目标对象类型 |
| `target_id` | BIGINT | NULL | NULL | 目标对象 ID |
| `detail` | VARCHAR(500) | NULL | NULL | 变更详情，建议存 `{"before":…,"after":…}` 的 JSON 摘要 |
| `ip` | VARCHAR(45) | NULL | NULL | 操作来源 IP |
| `create_time` | DATETIME | NOT NULL | `CURRENT_TIMESTAMP` | — |

索引：`idx_operator_time(operator_id, create_time)`、`idx_module_action_time(module, action, create_time)`、`idx_target(target_type, target_id)`、`idx_create_time(create_time)`。

**为什么不和 `status_log` 合并——这是答辩必问题。** 两者记录的是**不同主语**：

| | `status_log` | `operation_log` |
|---|---|---|
| 记什么 | **数据的状态变化**（报名单从 `WAITLISTED` 到 `REGISTERED`） | **人做的管理动作**（管理员把某账号停用） |
| 谁写入 | 只由 `RegistrationStateMachine.transit()` 写 | 各管理接口写 |
| 有无业务强约束 | 有，必须与 `registration.status` 同步 | 无，纯记录 |
| 查询场景 | 报名时间线展示（按单号查） | 审计追溯（按人 / 按模块查） |

合并会让"时间线"表里混进"关闭讲座"这类与单张报名单无关的记录，前端渲染时间线还要额外过滤。两张表各自最简。

## 10. `notification` —— 站内通知（2 万行）

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键 |
| `user_id` | BIGINT | NOT NULL | — | 接收人，物理外键 → `sys_user.id`，`ON DELETE CASCADE` |
| `title` | VARCHAR(100) | NOT NULL | — | 标题 |
| `content` | VARCHAR(500) | NULL | NULL | 正文 |
| `type` | TINYINT | NOT NULL | 1 | 1 候补转正 / 2 讲座变更 / 3 系统公告 / 4 评价提醒 |
| `lecture_id` | BIGINT | NULL | NULL | 关联讲座，物理外键 → `lecture.id`，`ON DELETE CASCADE` |
| `registration_id` | BIGINT | NULL | NULL | 关联报名单，**跨域逻辑外键，不建约束** |
| `read_flag` | TINYINT | NOT NULL | 0 | 0 未读 / 1 已读 |
| `read_time` | DATETIME | NULL | NULL | 首次标记已读时间 |
| `deleted` / `create_time` / `update_time` | — | — | — | 公共字段 |

索引：`idx_user_read_time(user_id, read_flag, create_time)`、`idx_lecture(lecture_id)`。

**补的是业务闭环缺口**：学生报名满了进候补队列，候补转正后原"候补中"的人如果不主动刷新页面就永远不知道。四种 `type` 都对应真实触发点，不是假枚举——`1` 由 `RegistrationStateMachine` 在 `WAITLISTED → REGISTERED` 时写入，`4` 由 CronJob（`k8s/23-cronjob.yaml`）在讲座结束后触发。

**`idx_user_read_time` 的最左两列 `(user_id, read_flag)` 直接服务未读数角标**：`WHERE user_id = ? AND read_flag = 0` 走完索引即可得到 count，不需要回表，这是列表页每次刷新都会打的查询。

## 11. `lecture_material` —— 讲座资料（5 千行）

| 字段 | 类型 | 可空 | 默认 | 说明 |
|---|---|---|---|---|
| `id` | BIGINT | NOT NULL | — | 主键 |
| `lecture_id` | BIGINT | NOT NULL | — | 物理外键 → `lecture.id`，`ON DELETE CASCADE` |
| `name` | VARCHAR(100) | NOT NULL | — | 资料名，如「第 3 讲-PPT」 |
| `type` | TINYINT | NOT NULL | 1 | 1 PPT / 2 录播 / 3 文档 / 4 外链 |
| `url` | VARCHAR(500) | NOT NULL | — | 下载/播放地址 |
| `size_bytes` | BIGINT | NULL | NULL | 文件字节数；外链为 NULL |
| `uploader_id` | BIGINT | NULL | NULL | 上传人，物理外键 → `sys_user.id`，`ON DELETE SET NULL` |
| `visible_after_checkin` | TINYINT | NOT NULL | 0 | 1 仅签到后可见 / 0 公开 |
| `deleted` / `create_time` / `update_time` | — | — | — | 公共字段 |

索引：`idx_lecture(lecture_id)`、`idx_uploader(uploader_id)`。

**`visible_after_checkin` 是个有业务含义的开关，不是一个凑数的布尔位**：置 1 表示只有签到过的学生才能下载 PPT / 看录播，防止"只领资料不听讲"。前端详情页据此决定「下载」按钮是否置灰，**后端在下载接口再做一次校验**——只靠前端置灰不构成权限控制。

## 12. 触发器：把不可变约束写进数据库

`database/triggers/01_audit_and_capacity.sql` 定义 5 个触发器，全部在容器初始化时随 `03-triggers.sql` 安装：

| 触发器 | 时机 | 作用 |
|---|---|---|
| `trg_login_log_no_update` | BEFORE UPDATE `login_log` | `SIGNAL` 拦截，审计日志不可改 |
| `trg_login_log_no_delete` | BEFORE DELETE `login_log` | `SIGNAL` 拦截，审计日志不可删 |
| `trg_operation_log_no_update` | BEFORE UPDATE `operation_log` | 同上 |
| `trg_operation_log_no_delete` | BEFORE DELETE `operation_log` | 同上 |
| `trg_registration_capacity_guard` | BEFORE INSERT `registration` | **名额兜底**：直连 INSERT 绕过应用层时，超额直接 `SIGNAL` |

**为什么要有 `trg_registration_capacity_guard`——它是第二道防线。** 应用层的并发控制靠 `SELECT … FOR UPDATE` 锁讲座行 + 条件更新（见 6.1 节），已经能做到 20 并发抢 5 个名额零超卖（evidence/02 场景 A）。但那是**应用层**的保证；如果有人绕过接口直连数据库 INSERT，应用层的锁根本不在链路上。触发器在**引擎层**再挡一次，实测 5 轮 × 20 条直连 INSERT 每轮恰好 5 条入库、其余 15 条被 `SIGNAL` 拒绝（`LSP-20002`）。两层防护的代价是每次报名多一次触发器调用，实测 20 并发整轮 894ms，可接受。

**为什么触发器必须在建表之后装**：文件里含 `DELIMITER`，只有 mysql 命令行客户端认识这个指令；换成 JDBC 执行会报语法错误。所以 `compose.yaml` 把它挂成 `03-triggers.sql`（序号保证排在 schema 与 seed 之后），而不是塞进 `schema.sql`。

## 13. 索引与"为什么不是越多越好"

全库二级索引，每一条都能对应到具体接口（见各表"支撑的查询"列）。没有为了"看起来专业"而加的冗余索引：

- 没有给 `lecture.title` 加全文索引：列表页的 `keyword` 是 `LIKE '%x%'`，前缀模糊匹配用不上 B+Tree 索引，这是**已知的取舍**——数据量在千级以内，全表扫描可接受；若将来要优化，正确方向是引入全文索引或外部搜索引擎，而不是给 `title` 加一个用不上的普通索引。
- 没有给 `registration.status` 单独建索引：它永远和 `user_id` 或 `lecture_id` 一起出现在 `WHERE` 里，单独索引会被复合索引覆盖。
- `sys_user.student_no` 的唯一键同时承担了"按学号查询"的索引职责。

## 14. 场地、座位、路线与密码申请（`05` / `09` 分片）

这四张表是 2026-12-10 之后加的，不在最初 12 表里，但同样是"有接口真在读写的表"，不是凑数表。

### 14.1 `venue` —— 场地（教室 / 讲堂 / 报告厅）

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | BIGINT | 雪花主键 |
| `name` / `building` / `floor` / `room_no` | — | 名称与物理位置，`floor` 用于路线算"上下楼" |
| `type` | TINYINT | 1 教室 / 2 讲堂 / 3 报告厅 |
| `capacity` | INT | 可容纳人数 |
| `grid_rows` / `grid_cols` | INT | 座位图的行列数，**与 `capacity` 可以不等**：报告厅可能只开放部分区域线上选座 |
| `facilities` | VARCHAR(200) | 投影 / 音响 / 无障碍通道，逗号分隔 |
| `status` | TINYINT | **1 空闲 / 2 使用中 / 3 检修中**（三态，2026-12-16 由两态扩成三态） |

索引：`idx_status_capacity(status, capacity)`（主办方挑教室时"只看空闲 + 按容量挑"是一条索引走完）、`idx_type`。

**权限落在查询条件上，不靠前端藏按钮**：主办方只拿到 `status=1` 的场地；`PATCH /venues/{id}/status` 在服务层判 `UserContext.isAdmin()`，主办方调用直接 40004。只有管理员能改状态，这是需求里明确的一条。

### 14.2 `venue_seat` —— 座位（选座图）

| 字段 | 类型 | 说明 |
|---|---|---|
| `venue_id` | BIGINT | 物理外键 → `venue.id`（`ON DELETE CASCADE`） |
| `seat_no` | VARCHAR(10) | 座位号，如 `A1` / `B12` |
| `row_no` / `col_no` | INT | 行列坐标，前端按它定位 |
| `zone` | VARCHAR(10) | 前区 / 中区 / 后区，由行号推导，座位图按区留白 |
| `seat_type` | TINYINT | 1 普通 / 2 靠过道 / 3 无障碍 |
| `status` | TINYINT | **1 可选 / 0 停用**（不是"已选"） |
| `position_desc` | VARCHAR(30) | `06` 分片补的"A 区 12 排 13 列"，给路线文案用 |

唯一键 `uk_venue_seat(venue_id, seat_no)`：并发选座时数据库兜底，同一场地不会出现两个同号座位。

**关键设计：座位"被占用"不写在这张表上。** 占位事实落在 `registration.seat_no`，配唯一键 `uk_lecture_seat(lecture_id, seat_no)`。理由很直接——`venue_seat` 是场地级静态数据，同一间教室上午有讲座、下午有另一场，如果把"已选"写回 `venue_seat.status`，第二场就永远选不动了。放在报名单上，天然按 `lecture_id` 隔离。

选座的并发做法是**先条件更新、再看影响行数**（`UPDATE … WHERE status=0` 或撞 `uk_lecture_seat`），而不是"先查再插"：后者在 20 并发下必然出现两个学生都以为自己选上了。

### 14.3 `venue_route` —— 场地路线

| 字段 | 类型 | 说明 |
|---|---|---|
| `venue_id` | BIGINT | 物理外键 → `venue.id` |
| `route_type` | VARCHAR(16) | `ENTRY` 入场 / `SEAT` 入座 / `EXIT` 退场 / `EMERGENCY` 疏散 / `TOILET` 洗手间 |
| `name` / `direction` | VARCHAR | 路线名与文字指引（给不看图的人） |
| `path_json` | VARCHAR(500) | 折线坐标 `"x1,y1;x2,y2;…"`，画布 0~100 归一化 |
| `color` / `sort` / `status` | — | 展示用 |

索引 `idx_venue_type(venue_id, route_type, sort)`。

**为什么坐标存字符串而不存 GIS 几何类型**：前端用 SVG 直连这些点画线，不依赖任何地图服务，离线也能演示；换 MySQL 版本也不用迁数据类型。代价是不能做空间索引，但路线是"按场地 + 类型"整取，本来就不需要空间查询。

**按座位的个性化路线不入库**：`GET /venues/lectures/{lectureId}/seat-route` 里"从我这张座位最近的门进去"是运行时算的——由座位 `row_no/col_no` 与门的坐标推出入口与转向点，不同座位结果不同。入库会变成"每个座位 × 每场讲座"组合爆炸，且改一次门的位置就得全量重算。

### 14.4 `password_reset_request` —— 忘记密码申请单

| 字段 | 类型 | 说明 |
|---|---|---|
| `student_no` / `real_name` | VARCHAR | 学号即登录名，姓名供管理员核对 |
| `contact` / `reason` | VARCHAR | 联系方式与申请说明 |
| `status` | TINYINT | 0 待审核 / 1 已重置 / 2 已拒绝 |
| `remark` / `handler_id` / `handle_time` | — | 处理备注、处理人、处理时间，留审计痕迹 |

索引：`idx_status_create(status, create_time)`（管理员按状态取待办，按时间排序）、`idx_student_status(student_no, status)`（查重：同一学号不能有两条待处理）。

**为什么不做"学生自助改密"**：只要知道学号就能改别人的密码，等于把账号体系送人。所以通道是"提交申请 → 管理员核验 → 重置为初始密码"。**这张表不做逻辑删除**——它是一条审计凭证，管理员点错了也要留痕。

## 15. 变更记录

| 日期 | 变更 | 影响 |
|---|---|---|
| 2026-12-01 | 三份分片拆分编写，01/02 完成 | 建立 5 表 |
| 2026-12-07 | `LectureStatus` 改为 6 态（删 `CANCELLED`，按流转顺序重排 0~5） | `lecture.status` 的 code 语义随之调整，seed 已同步 |
| 2026-12-07 | 汇总本文档；`03` 分片 `checkin_record` / `feedback` 定稿并入 | 7 表全部落地 |
| 2026-12-09 | 新增 `04` 分片：`login_log`、`operation_log`、`notification`、`lecture_material`；`01` 分片新增 `lecture_category`；`lecture` 加 `category_id` 物理外键 | 7 表 → **12 表**；接口 33 → 37；造数后 12 表合计 1,327,097 行 |
| 2026-12-09 | 触发器补齐到 5 个（4 个审计不可变守卫 + 1 个名额兜底守卫） | 直连 INSERT 超卖被引擎层拦截，见 evidence/02 场景 B |
| 2026-12-09 | `02` 分片补 `idx_lecture_applied`、`idx_applied_at` 两条索引 | 深分页与候补队首查询优化，见 evidence/01 场景 6、7c |
| 2026-12-10 | 新增 `05` 分片：`venue`、`venue_seat`、`venue_route`；`lecture` 加 `venue_id`，`registration` 加 `seat_no`/`seat_assign_type` + `uk_lecture_seat` | 12 表 → **15 表**；讲座可按教室选座，路线按座位个性化 |
| 2026-12-16 | `venue.status` 由两态扩为三态（1 空闲 / 2 使用中 / 3 检修中），仅管理员可改 | 主办方选教室只剩 `status=1`，`PATCH /venues/{id}/status` 加管理员判定 |
| 2026-12-17 | 新增 `09` 分片：`password_reset_request` | 15 表 → **16 表**；登录页忘记密码走"申请 + 管理员重置"，不开放自助改密 |
