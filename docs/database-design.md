# LectureSignPlatform 数据库设计说明

> 对应评分项：**B1 需求与数据库设计（8 分）**。
> 本文档描述库表结构、索引设计与其支撑的查询，所有内容与 `database/modules/` 下的 DDL 一一对应，不写"计划中的设计"当既成事实。
> 主笔：lqk；01 分片由 zjx、02 分片由 lhg 补充，表结构以 `database/modules/` 下分片 SQL 为准。

## 0. 当前状态

| 分片 | 表 | 状态 |
|---|---|---|
| `01_zjx_user_lecture.sql` | `sys_role`、`sys_user`、`lecture` | ✅ 已定稿并入库 |
| `02_lhg_registration.sql` | `registration`、`status_log` | ✅ 已定稿并入库 |
| `03_lqk_checkin_feedback.sql` | `checkin_record`、`feedback` | ✅ 已定稿（lqk） |

已建 7 张表。第 3~7 节按表给出字段定义、索引与设计决策。

**数据量**：`sys_role` 为角色字典，按业务实际只有 3 条（学生 / 主办方 / 管理员），不硬凑假角色以免污染 `Role` 枚举与前端 `meta.roles`；老师要求的"每表 ≥10 条"由 `sys_user`（10 条）、`lecture`（10 条）、`registration`（12 条）承担。

## 1. 全库统一约定

这七条对所有分片都成立，任何一条被破坏都会在合并或部署时出问题：

| # | 约定 | 原因 |
|---|---|---|
| 1 | 主键 `BIGINT`，值由应用层雪花算法生成（MyBatis-Plus `ASSIGN_ID`），**不写 `AUTO_INCREMENT`** | 分片建表时若有人用自增、有人用雪花，外键两侧类型策略不一致；且多实例部署下自增会冲突 |
| 2 | 时间统一 `DATETIME`，不用 `TIMESTAMP` | `TIMESTAMP` 受 `time_zone` 影响，容器与宿主机时区不一致时会出现 8 小时偏移 |
| 3 | 逻辑删除 `deleted TINYINT DEFAULT 0`，查询由 MyBatis-Plus `@TableLogic` 自动追加 `deleted = 0` | 业务侧永久删除讲座会连带破坏历史报名单的指向 |
| 4 | 引擎 `InnoDB`，字符集 `utf8mb4`，排序规则 `utf8mb4_0900_ai_ci` | `utf8mb3` 存不了 emoji；排序规则不统一会导致 JOIN 时索引失效 |
| 5 | **不建物理外键**，只用逻辑关联 | 物理外键会让"按分片顺序总装"变成强耦合，且逻辑删除与物理外键语义冲突（父表 `deleted=1` 子表仍存在） |
| 6 | `schema.sql` / `seed.sql` / 分片内部**不写 `USE`、不出现库名** | 库名 `LectureSignPlatform` 是混合大小写：Windows 的 MySQL 默认 `lower_case_table_names=1` 不敏感，Linux 容器为 `=0` 敏感。写死库名会在容器里报"Unknown database" |
| 7 | 每个分片开头按反序 `DROP TABLE IF EXISTS`，可重复执行 | M1 阶段需要反复重建验证，缺 Drop 就得手动清库 |

## 2. ER 图

```mermaid
erDiagram
    SYS_ROLE ||--o{ SYS_USER : "role_code 字典"
    SYS_USER ||--o{ LECTURE : "organizer_id 主办"
    SYS_USER ||--o{ REGISTRATION : "user_id 报名"
    LECTURE ||--o{ REGISTRATION : "lecture_id"
    REGISTRATION ||--o{ STATUS_LOG : "registration_id 流转日志"
    REGISTRATION ||--|| CHECKIN_RECORD : "一期最多一次签到"
    REGISTRATION ||--o| FEEDBACK : "一期最多一次评价"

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
    LECTURE {
        BIGINT id PK
        BIGINT organizer_id FK "逻辑关联 sys_user.id"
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
```

文字版关系（便于 docx 排版与口头讲解）：

```
sys_role 1 ──< sys_user        role_code 逻辑关联（多对一，字典表）
sys_user 1 ──< lecture         organizer_id：一个主办方创建多场讲座
sys_user 1 ──< registration    user_id：一个学生有多条报名
lecture  1 ──< registration    lecture_id：一场讲座有多条报名
registration 1 ──< status_log  registration_id：一张报名单有多条流转记录
registration 1 ──1 checkin_record（一对一）
registration 1 ──0|1 feedback（一对零或一，未听讲/未评价为空）
```

**注意 `status_log` 与 `registration` 是一对多而不是一对一**：一张报名单会经历 `WAITLISTED → REGISTERED → CHECKED_IN → ATTENDED → EVALUATED → ARCHIVED` 多次流转，每次都要留痕，这是 B4 评分项"每次流转都有记录"的落点。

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

## 8. 索引与"为什么不是越多越好"

全库二级索引，每一条都能对应到具体接口（见各表"支撑的查询"列）。没有为了"看起来专业"而加的冗余索引：

- 没有给 `lecture.title` 加全文索引：列表页的 `keyword` 是 `LIKE '%x%'`，前缀模糊匹配用不上 B+Tree 索引，这是**已知的取舍**——数据量在千级以内，全表扫描可接受；若将来要优化，正确方向是引入全文索引或外部搜索引擎，而不是给 `title` 加一个用不上的普通索引。
- 没有给 `registration.status` 单独建索引：它永远和 `user_id` 或 `lecture_id` 一起出现在 `WHERE` 里，单独索引会被复合索引覆盖。
- `sys_user.student_no` 的唯一键同时承担了"按学号查询"的索引职责。

## 9. 变更记录

| 日期 | 变更 | 影响 |
|---|---|---|
| 2026-12-01 | 三份分片拆分编写，01/02 完成 | 建立 5 表 |
| 2026-12-07 | `LectureStatus` 改为 6 态（删 `CANCELLED`，按流转顺序重排 0~5） | `lecture.status` 的 code 语义随之调整，seed 已同步 |
| 2026-12-07 | 汇总本文档；`03` 分片 `checkin_record` / `feedback` 定稿并入 | 7 表全部落地 |
