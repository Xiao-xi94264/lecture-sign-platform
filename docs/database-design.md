# 数据库设计说明

> 项目：lecture-sign-platform · 讲座签到与反馈平台
> 库名：`LectureSignPlatform`（混合大小写，全组写法必须完全一致）
> 主笔：lqk；各域表由对应 owner 补充，表结构以 `database/modules/` 下分片 SQL 为准。

## 1. 设计概述

### 1.1 通用约定（三人一致，勿单独改动）

| 项 | 约定 |
|---|---|
| 数据库 | MySQL 8.0，引擎 InnoDB |
| 字符集 | `utf8mb4`，排序规则 `utf8mb4_0900_ai_ci` |
| 主键 | `BIGINT`，值由应用侧 MyBatis-Plus `ASSIGN_ID`（雪花算法）生成，**禁止自增** |
| 审计字段 | 每张业务表均含 `create_time`、`update_time`、`deleted`，由 MyBatis-Plus 自动填充 |
| 逻辑删除 | `deleted TINYINT NOT NULL DEFAULT 0`（0 正常 / 1 已删除），实体侧配 `@TableLogic` |
| 时间类型 | `DATETIME`，JSON 输出 `yyyy-MM-dd HH:mm:ss`，时区 `Asia/Shanghai` |
| 跨表关联 | **逻辑关联，不建物理外键**；关联完整性由对应 Service 校验 |

### 1.2 为什么不建物理外键

- 模块按业务域垂直切片，跨域只允许调用对方 Service，不直接写对方表；物理外键会把分片 DDL 的建表顺序和删表操作绑死，不利于并行开发。
- 报名单的状态流转只能经由 `RegistrationStateMachine` 统一推进并写 `status_log`，外键级联/约束不参与这套状态机。
- 逻辑删除下，物理外键与"删除后可复用同一业务键"的唯一索引策略容易冲突，因此唯一索引按 `(业务关联键, deleted)` 组合设计。

## 2. ER 关系总览

```mermaid
erDiagram
    sys_user ||--o{ registration : "提交报名"
    lecture ||--o{ registration : "包含场次"
    registration ||--|| checkin_record : "对应一次签到"
    registration ||--o| feedback : "对应一条评价"
    lecture ||--o{ checkin_record : "冗余按场统计"
    lecture ||--o{ feedback : "冗余按场统计"
```

关系说明：

- 一名学生（`sys_user`）可有多条报名记录（`registration`）；一场讲座（`lecture`）可被多条报名记录关联。
- 一条报名记录 **最多对应一条** 签到记录（`checkin_record`，一对一）。
- 一条报名记录 **最多对应一条** 评价（`feedback`，一对零或一；未听讲/未评价即为空）。
- `checkin_record`、`feedback` 上的 `lecture_id` 是冗余列，用于按讲座维度聚合统计与列表展示，避免每次查询都回联 `registration`。

## 3. 表清单

| 表名 | 归属 | 业务含义 | 状态 |
|---|---|---|---|
| `sys_role` | zjx | 角色字典 | 待 zjx 补 DDL 与说明 |
| `sys_user` | zjx | 平台用户（学生 / 主办方 / 管理员） | 待 zjx 补 |
| `lecture` | zjx | 讲座发布与状态 | 待 zjx 补 |
| `registration` | lhg | 报名记录与名额、状态机载体 | 待 lhg 补 |
| `status_log` | lhg | 报名状态流转日志（只追加） | 待 lhg 补 |
| `checkin_record` | lqk | 签到核销记录 | 已落地，见 4.1 |
| `feedback` | lqk | 讲座评价（评分 + 评语） | 已落地，见 4.2 |

---

## 4. 签到核销与评价（lqk 域）

### 4.1 `checkin_record` 签到核销记录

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

### 4.2 `feedback` 讲座评价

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

- 评分范围在数据库层用 CHECK 约束兜底，Service 层再做一次校验；超出 `1~5` 的值在入库阶段即被拦截（本机 MySQL 8.0.27 实测 `score=6` 被拒绝、`score=5` 可入库）。
- `anonymous` 仅影响前端列表是否展示评价人，不影响评分聚合；后端返回评价列表时需按匿名标记决定是否带出评价人信息。
- `content` 长度上限 500，允许为空，对应"只打分不写评语"的场景。

---

## 5. 账号权限与讲座（zjx 域，待补充）

> 本节由 zjx 按 `database/modules/01_zjx_user_lecture.sql` 补充：`sys_role`、`sys_user`、`lecture` 的字段定义、索引与约束说明。

- 待补：角色表字段与角色编码字典。
- 待补：用户表字段（账号、密码密文、昵称、角色关联、启用状态）。
- 待补：讲座表字段（标题、主讲人、名额、时间、状态等）与状态字典。

## 6. 报名与名额（lhg 域，待补充）

> 本节由 lhg 按 `database/modules/02_lhg_registration.sql` 补充：`registration`、`status_log` 的字段定义、索引与并发控制说明。

- 待补：报名记录字段（学生、讲座、名额占用、当前状态、候补位次等）与防重复报名唯一索引。
- 待补：状态日志字段（报名单、原状态、目标状态、操作人、备注、时间）及只追加约束。
