# 讲座签到与反馈平台 需求规格说明书

> 项目：`g12`（不允许连字符处写作 `ctts_g12`）
> 选题：T29 讲座签到与反馈平台｜课程分组：第 12 组
> 适用课程：《JavaWeb 后端开发技术》《MVVM 前端框架开发技术》《Docker 云容器与管理技术》
> 版本：v1.3｜主笔：zjx（组长）｜参与：lhg（报名与名额）、lqk（签到 / 评价 / 统计）
> 编制日期：2026-12-07｜最近校订：2026-12-10｜对应代码基线：`main` @ `0eae9f6`

---

## 1 文档说明

### 1.1 目的与读者

本文定义平台的功能边界、角色权限、状态模型、业务规则与验收口径，作为后端接口实现、前端页面开发、数据库设计、接口测试用例与课程设计报告的共同依据。

读者：本组三名成员、评审教师。凡与本文冲突的实现，一律以本文为准；需要改动规则时按 1.4 记录修订并同步三位 owner。

### 1.2 编制依据

| 来源 | 用途 |
|---|---|
| `docs/team/division.md` | 分工、命名常量、状态机口径、错误码分段 |
| `docs/team/env-baseline.md` | 版本基线与数据契约 |
| `docs/team/progress-check.md` | 里程碑与评分自查项 |
| 现有代码（`main` 与两条功能分支） | 已实现的接口、状态流转、错误码取值 |

> 说明：`docs/api-contract.md` 一类的独立契约文件未单独维护，接口签名以第 9 节为准，并与 Knife4j 在线文档（`/api/doc.html`）保持一致。

### 1.3 术语与缩写

| 术语 | 含义 |
|---|---|
| 讲座（Lecture） | 一次可报名的宣讲活动，含标题、主讲人、地点、起止时间、名额、状态 |
| 报名单（Registration） | 一个用户对一场讲座的报名记录，一人一场最多一条 |
| 候补（Waitlist） | 名额已满时的排队状态，按队号先进先出 |
| 转正（Promote） | 候补记录在有名额时转为正式报名 |
| 签到码（Sign Code） | 讲座发布时生成的 8 位码，核销时校验，形如 `LS` + 6 位 |
| 未到场（NO_SHOW） | 讲座结束仍未签到的终态，不允许复活 |
| 到场率 | 签到人数 ÷ 报名人数（有效报名口径见 BR-09） |
| JWT | JSON Web Token，登录成功后签发的无状态凭证 |
| 端口（Port） | 本项目特指跨域读取数据的接口，如 `LectureQueryPort`、`UserLookupPort` |

### 1.4 修订记录

| 版本 | 日期 | 修改人 | 说明 |
|---|---|---|---|
| v0.1 | 2026-12-01 | zjx | 骨架阶段初稿：角色、主流程、接口清单 |
| v0.5 | 2026-12-05 | zjx | 补报名异常分支、名额语义、错误码分段 |
| v1.0-rc1 | 2026-12-07 | zjx | 按已合并代码校正：讲座状态 6 态、报名 8 态、33 个接口、错误码与实现对齐、补验收用例与遗留问题 |
| v1.1 | 2026-12-09 | zjx | M2/M3 收尾：4.4～4.6 状态按实测改为已通过；到场率口径修正；第 8 章页面清单、路由表、组件清单按实际代码重写（路由改为 `/lectures`、`/lectures/:id`，组件 6→7，补 `FeedbackPanel`）；追踪矩阵同步 |
| v1.2 | 2026-12-10 | zjx | 接口清单 33 → **37**：新增讲座分类 4 个（含 `categoryId=0` 哨兵值说明）；`11xxx` 补 11005/11006/11007；**更正 `GET /checkins` 的权限口径**（原写「登录，学生本人」，实际仅主办方/管理员可查，对学生开放属越权读取）；`openapi.json` 重新导出为 27 路径 / 37 操作 |
| v1.3 | 2026-12-10 | zjx | 按代码与环境实测重校：R-08 标为已解决（PV/PVC 已在真实集群 Bound）；文件头版本号从 `v1.0-rc1` 追平为 v1.3；基线改记为 `0eae9f6` |

---

## 2 项目概述

### 2.1 选题与目标

面向校内讲座场景，提供「发布 → 报名 → 签到 → 听讲 → 评价」的闭环，并针对两个高频异常给出可演示的处理：**超员限流（候补队列）** 与 **未签到取消（NO_SHOW）**。统计侧的核心指标是 **到场率**。

### 2.2 业务主线

```
主办方发布讲座 ──▶ 学生浏览并报名 ──▶（名额满则进候补，有人取消则队首自动转正）
                                   │
                                   ▼
                        讲座开始，主办方用签到码核销 ──▶ 标记已听讲
                                   │
                                   ▼
                            学生提交评价 ──▶ 统计到场率与评分
```

### 2.3 范围

**本期交付（in scope）**：账号与权限、讲座发布与状态流转、报名与候补、签到核销、评价、统计、健康检查、容器化与 K8s 部署、故障演练（F2）。

**不做（out of scope）**：详见第 12 节。

### 2.4 技术基线

| 层 | 版本 |
|---|---|
| JDK | 21.0.5（`java.version=21`，2026-12-18 由 17 升级） |
| Spring Boot | 3.3.5（Web / Validation） |
| MyBatis-Plus | 3.5.7（禁 3.5.9+，`selectBatchIds` 等 API 在 3.5.9 改名） |
| MySQL | 8.0.40（容器）；本机开发实例为 9.7.1，DDL 只用 8.0 已有特性 |
| 前端 | Vue 3.5.13 / Vite 5.4.11 / Element Plus 2.8.8 / Pinia |
| Node | 22.22.2（npm 10.9.7，`.nvmrc` 已锁） |
| 部署 | Docker 多阶段镜像 + K8s（Namespace / Deployment / Service / Ingress / HPA） |

---

## 3 角色与权限

### 3.1 角色定义

| 角色 | `role_code` | 枚举 | 说明 |
|---|---|---|---|
| 学生 | 1 | `Role.STUDENT` | 自助注册产生，只能看到已发布及之后的讲座 |
| 主办方 | 2 | `Role.ORGANIZER` | 由管理员创建/授权，管理自己创建的讲座与报名单 |
| 管理员 | 3 | `Role.ADMIN` | 全站数据、用户启停、可操作任意讲座 |

> **单角色模型**：`sys_user.role_code` 存 int，一人一个角色，**不建 `sys_user_role` 关联表**。理由：本平台没有"一人多角色"的业务场景，多表关联只会让每次鉴权多一次 join。`sys_role` 仅作字典表供前端渲染角色名。

### 3.2 权限矩阵

| 功能 | 学生 | 主办方 | 管理员 |
|---|:--:|:--:|:--:|
| 注册 / 登录 / 查看与修改本人资料 / 改密码 | ✅ | ✅ | ✅ |
| 浏览讲座列表与详情 | ✅ 仅非草稿 | ✅ 全部 | ✅ 全部 |
| 创建 / 编辑 / 流转 / 删除讲座 | ❌ | ✅ 仅本人创建 | ✅ 任意 |
| 查看讲座签到码 | ❌ | ✅ 仅本人创建 | ✅ 任意 |
| 报名 / 取消本人报名 | ✅ | ✅ | ✅ |
| 查看本人报名单 | ✅ | ✅ | ✅ |
| 某讲座的报名列表、审核、候补转正、未签到判定 | ❌ | ✅ | ✅ |
| 批量核销 / 标记已听讲（管理端核销他人） | ❌ | ✅ | ✅ |
| 自助签到（本人凭签到码） | ✅ 本人已报名 | ✅ | ✅ |
| 提交评价 | ✅ 仅本人已听讲 | ✅ | ✅ |
| 统计（到场率 / 单场 / 总览） | ❌ | ✅ 本人讲座 | ✅ 全站 |
| 用户分页列表、启用/禁用账号 | ❌ | ❌ | ✅ |

### 3.3 权限实现原则

1. **前端路由守卫只负责"看不见按钮"**，后端必须再校验一次；越权用例见第 11 节 UC-09～UC-12。
2. 后端统一从 `UserContext`（`JwtInterceptor` 写入，同时发布到 request attribute `userId` / `role` / `roleCode`）取当前用户，**不接受前端传入操作人 ID**——后者等于把越权入口开在参数里。
3. 报名、签到两域的 `CurrentUserResolver` 只读上述 attribute，**不保留请求头兜底**（`X-User-Id` / `X-User-Role` 可被任意伪造，属请求头提权）。

---

## 4 功能需求

状态标记：✅ 已实现并实测通过｜🟡 部分完成或有未验证项｜⏳ 已提交在功能分支、待合并｜⬜ 未开始

### 4.1 账号与认证（owner: zjx）

| 编号 | 需求 | 关键规则 | 状态 |
|---|---|---|---|
| FR-A01 | 学生自助注册 | 角色固定为学生，**请求体不接受 `roleCode`** | ✅ |
| FR-A02 | 用户名 / 学号唯一 | 唯一键不含 `deleted`，逻辑删除后不可复用；查重需绕开 `deleted=0` | ✅ |
| FR-A03 | 登录签发 JWT | HS256；claim 仅 `uid/username/role/realName`；默认有效期 7200 秒 | ✅ |
| FR-A04 | 登录失败与禁用区分 | 用户不存在与密码错统一返回 `10001`；禁用返回 `10002`（先校密码再判状态） | ✅ |
| FR-A05 | 获取当前用户 | `GET /auth/me`，返回角色码与角色名 | ✅ |
| FR-A06 | 修改本人资料 | 姓名/学院/班级/手机/邮箱/头像；字段为 `null` 表示不修改 | ✅ |
| FR-A07 | 修改密码 | 校验原密码；新旧相同拒绝 | ✅ |
| FR-A08 | 退出登录 | 无状态 JWT，服务端不吊销凭证，仅记日志；前端清除本地 token | ✅ |
| FR-A09 | 用户分页与启停 | 仅管理员；禁止禁用自己、禁止禁用最后一个启用中的管理员 | ✅ |
| FR-A10 | 令牌校验 | 缺 token → `40003`；无效/过期/篡改 → `10003` | ✅ |

> FR-A09 不提供独立前端页面，演示走 Knife4j（`/api/doc.html`）。

### 4.2 讲座发布与管理（owner: zjx）

| 编号 | 需求 | 关键规则 | 状态 |
|---|---|---|---|
| FR-L01 | 讲座分页筛选 | 关键字（标题/主讲人/地点）、状态、开始日期区间、主办方；`page` 从 1 起，`pageSize` 默认 10 上限 100 | ✅ |
| FR-L02 | 讲座详情 | 非本人草稿按"不存在"返回 `11001`，不暴露存在性 | ✅ |
| FR-L03 | 创建讲座 | 落库为 `DRAFT`；`end_time` 必须晚于 `start_time` | ✅ |
| FR-L04 | 编辑讲座 | 仅 `DRAFT`、`PUBLISHED` 可改 | ✅ |
| FR-L05 | 状态流转 | 按第 5.1 节允许表；发布时校验开始时间未过，并生成签到码 | ✅ |
| FR-L06 | 删除讲座 | 仅 `DRAFT` 可删（逻辑删除）；已有人报名时拒绝 | ✅ |
| FR-L07 | 签到码可见性 | 仅主办方本人与管理员可见，学生返回 `null` | ✅ |
| FR-L08 | 主办方姓名回填 | 通过 `UserLookupPort` 批量取，不做跨域 JOIN | ✅ |

### 4.3 报名与名额限流（owner: lhg）

| 编号 | 需求 | 关键规则 | 状态 |
|---|---|---|---|
| FR-R01 | 报名 | 讲座须 `PUBLISHED` 且未开始；名额满自动转候补并分配队号 | ✅ |
| FR-R02 | 一人一场唯一 | `uk_lecture_user` 约束；重复报名返回 `20003` | ✅ |
| FR-R03 | 取消报名 | 仅本人；`REGISTERED` / `WAITLISTED` 可取消；**无时间限制** | ✅ |
| FR-R04 | 候补自动补位 | 原记录占名额时，取消后队首在同事务内自动转正 | ✅ |
| FR-R05 | 我的报名 / 报名详情 | 分页 + 状态时间线；详情含当前身份可执行动作 | ✅ |
| FR-R06 | 审核报名 | 管理员 / 主办方；仅 `REGISTERED` 可审核，状态不变、只记审核人与时间 | ✅ |
| FR-R07 | 候补列表与手动转正 | 按队号正序；转正前再查一次剩余名额，满则 `20005` | ✅ |
| FR-R08 | 未签到判定 | 管理员触发或定时任务；讲座**开始后**才可判定；判负后不补位 | ✅ |
| FR-R09 | 定时扫描 | 每 10 分钟扫一次，仅处理 24 小时内结束、非草稿的讲座（见 BR-08） | ✅ |

### 4.4 签到核销（owner: lqk）

| 编号 | 需求 | 关键规则 | 状态 |
|---|---|---|---|
| FR-C01 | 签到 | 校验签到码、时间窗、是否已报名；成功后报名单转 `CHECKED_IN` | ✅ |
| FR-C02 | 批量核销 | 主办方对一场讲座批量标记已签到；重复的跳过并回报条数 | ✅ |
| FR-C03 | 签到记录查询 | 按讲座分页；含操作人与时间；**仅主办方/管理员可查**，学生 `40004` | ✅ |
| FR-C04 | 标记已听讲 | 由签到推进到 `ATTENDED`，可批量 | ✅ |

> 写链路已打通：`RegistrationReadPort` / `RegistrationTransitionPort` 的实现类落在 `registration/support/`，
> 2026-12-09 全链路实测「报名 → 自助签到 → 标记听讲 → 提交评价」四步均 `code=0`，`status=EVALUATED`，
> `status_log` 四条完整。证据见 `evidence/m2-e2e-checkin.md`。
>
> 2026-12-17 页面改造：签到核销页不再手填讲座 ID / 报名记录 ID，改为主办方「选讲座 → 报名名单（核销签到 / 标记听讲 / 未签到取消 / 候补转正）→ 本场签到流水」三步点选；学生端从「我的报名」下拉里选讲座再填签到码。
> 报名列表的 `userName` 经新增的 `UserNamePort`（auth 域实现）批量回填，不再显示 `用户 #ID`。

### 4.5 评价（owner: lqk）

| 编号 | 需求 | 关键规则 | 状态 |
|---|---|---|---|
| FR-F01 | 提交评价 | 仅 `ATTENDED` 之后可评；一场一人一条；评分 1～5 | ✅ |
| FR-F02 | 评价列表 | 按讲座分页，匿名展示规则由 lqk 定义 | ✅ |
| FR-F03 | 评价推进状态 | 成功后报名单转 `EVALUATED` | ✅ |

### 4.6 统计（owner: lqk）

| 编号 | 需求 | 关键规则 | 状态 |
|---|---|---|---|
| FR-S01 | 到场率 | 签到数 ÷ 报名数，支持按讲座与时间区间聚合；分母口径见 BR-09 | ✅ |
| FR-S02 | 单场统计 | 某讲座的报名数、签到数、评价均分 | ✅ |
| FR-S03 | 总览统计 | 卡片数据：讲座数、报名数、到场率、均分 | ✅ |

> 到场率曾出现 116.67%（分子数 `checkin_record` 全部签到、分母只数有效报名状态，已归档报名单的签到进了分子却不在分母）。
> 已改为签到计数 `JOIN registration` 并按有效报名状态过滤，分子恒为分母子集，数学上不可能超过 100%。实测 70.00%，逐场均 ≤100%。

### 4.7 运维与平台（owner: zjx / 全员）

| 编号 | 需求 | 关键规则 | 状态 |
|---|---|---|---|
| FR-O01 | 健康检查 | `GET /api/health` 返回服务名、时间、数据库 `UP/DOWN`；供 K8s 探针使用，**走白名单不鉴权** | ✅ |
| FR-O02 | 容器化与部署 | 后端 Maven→JRE 17 多阶段、前端 Node→Nginx 多阶段；K8s 三 Deployment + Service + Ingress + HPA | 🟡 容器化已完成（compose 三服务 healthy、双镜像已建）；K8s 清单 11 份齐备，**Bound 状态未经真实集群验证** |
| FR-O03 | 发布与回滚 | 镜像 v1→v2、异常标签触发 `ImagePullBackOff`、`rollout undo` | ⬜ |
| FR-O04 | F2 故障演练 | Service selector 与 Pod 标签不一致导致 Endpoints 为空，按七段式记录 `INC-G12-001` | ⬜ |

---

## 5 状态模型

### 5.1 讲座状态（6 态，存 int code）

```
DRAFT(0) ──发布──▶ PUBLISHED(1) ──报名截止──▶ CLOSED(2) ──开始──▶ ONGOING(3) ──结束──▶ FINISHED(4) ──归档──▶ ARCHIVED(5)
                        └──────────────开始（允许跳过"截止"）──────▶ ONGOING(3)
```

允许的流转（不在表内的一律拒绝，错误码 `11002`）：

| 当前 | 可流转到 |
|---|---|
| `DRAFT` | `PUBLISHED` |
| `PUBLISHED` | `CLOSED`、`ONGOING` |
| `CLOSED` | `ONGOING` |
| `ONGOING` | `FINISHED` |
| `FINISHED` | `ARCHIVED` |
| `ARCHIVED` | 无（终态） |

三条硬规则：

1. **不允许回退**（`PUBLISHED→DRAFT`、`FINISHED→ONGOING` 均拒绝）。讲座公开后可能已有人报名，回退会让报名单、签到记录与讲座状态互相矛盾；撤销只能"删除 + 重建"。
2. **允许 `PUBLISHED` 直接到 `ONGOING`**。现实中报名截止与讲座开始常为同一时刻，强制先点"截止"会让漏点一次的操作把签到窗口永久锁死。
3. 重复流转（如 `PUBLISHED→PUBLISHED`）视为非法，顺带挡住重复提交，无需额外乐观锁。

### 5.2 报名单状态（8 态，存枚举名 `VARCHAR(20)`）

```
WAITLISTED ──转正──▶ REGISTERED ──签到──▶ CHECKED_IN ──确认到场──▶ ATTENDED ──评价──▶ EVALUATED ──归档──▶ ARCHIVED
     │                   │                    │                       │
     │取消               │取消                │归档                   │归档
     ▼                   ▼                    ▼                       ▼
 CANCELLED           CANCELLED            ARCHIVED                ARCHIVED
                         │
                         └──未签到──▶ NO_SHOW（终态）
 CANCELLED ──重新报名──▶ REGISTERED / WAITLISTED（复用同一行改状态）
```

| 当前 | 可流转到 |
|---|---|
| `WAITLISTED` | `REGISTERED`、`CANCELLED` |
| `REGISTERED` | `CHECKED_IN`、`CANCELLED`、`NO_SHOW`、`ARCHIVED` |
| `CHECKED_IN` | `ATTENDED`、`ARCHIVED` |
| `ATTENDED` | `EVALUATED`、`ARCHIVED` |
| `EVALUATED` | `ARCHIVED` |
| `CANCELLED` | `REGISTERED`、`WAITLISTED` |
| `ARCHIVED` / `NO_SHOW` | 无（终态） |

> **存储口径**：`registration.status`、`status_log.from_status` / `to_status` 存枚举名而非数字，`select * from status_log` 直接可读，且与跨模块手写 SQL 口径一致。`Role` 与 `LectureStatus` 仍存数字码，因为前端 `meta.roles` 按 `[1,2,3]` 比较——两种风格并存是刻意为之，不是遗漏。

### 5.3 状态变更的唯一入口

所有报名单状态变更必须调用 `RegistrationStateMachine.transit(id, target, operatorId, operatorType, remark)`，由该方法统一写 `status_log`。**禁止直接 `update registration set status = ...`**：状态日志缺一条，操作轨迹就断链，JavaWeb 评分项「业务状态流转可追溯」直接掉档。讲座侧同理，流转统一走 `LectureStateMachine`。

---

## 6 业务规则

| 编号 | 规则 |
|---|---|
| BR-01 | **名额语义**：`lecture.capacity` 为 0 或负数表示**不限名额**；限额时按"占用名额"的报名单计数（`REGISTERED` / `CHECKED_IN` / `ATTENDED` / `EVALUATED` 占用，`WAITLISTED` / `CANCELLED` / `NO_SHOW` / `ARCHIVED` 不占用） |
| BR-02 | **报名开放判定**：`status == PUBLISHED` 且 `start_time > now`。两个条件同时成立才允许报名，不引入独立的"报名截止时间"字段，避免两套判定标准互相打架 |
| BR-03 | **签到码**：发布时生成，格式 `LS` + 6 位（剔除 `0/O/1/I/L` 等易混字符），发布重试时会重新生成，因此 `sign_code` 只建普通索引、**不设唯一键**，查重与兜底由代码保证 |
| BR-04 | **签到码保密**：签到核销只校验码与时间窗、不校验人是否在现场，学生拿到码等于拿到一张可转发的远程签到券，因此接口层只对主办方本人与管理员返回 |
| BR-05 | **一人一场一单**：`uk_lecture_user (lecture_id, user_id)`；取消后重新报名复用同一行改状态，不新插入，保证日志链不断 |
| BR-06 | **并发扣名额**：报名在事务内先 `SELECT ... FOR UPDATE` 统计占用数再判定是否有座，避免两个请求同时读到"还剩 1 个"而超额 |
| BR-07 | **取消无时间限制**：当前实现不限制"开始前 N 小时不可取消"，取消即释放名额并触发候补补位。若后续要加限制，须同步前端提示与测试用例 |
| BR-08 | **未签到判定**：判定基准是 `end_time < now`（讲座已结束），状态是人工点的、会漏点，不能作为基准。定时任务每 10 分钟扫一次，只处理**最近 24 小时内结束**、非 `DRAFT` 的讲座——`markNoShowByLecture` 是"整场 `REGISTERED` 批量转 `NO_SHOW`"且无"已判定"标记，窗口过大会把演示库中的历史报名单当场改坏 |
| BR-09 | **到场率**：分母为"有效报名数"，口径与 BR-01 占用名额一致 = `REGISTERED/CHECKED_IN/ATTENDED/EVALUATED` 之和（不含 `WAITLISTED` / `CANCELLED` / `NO_SHOW` / `ARCHIVED`）；分子为 `checkin_record` 中实际核销签到的记录数（一人一场一条，按 `registration_id` 唯一）。讲座无有效报名时返回 0 而不是抛除零。**口径已与 `StatsService` 对齐**（2026-12-07）：到场率保留两位小数、均分保留一位，分母为 0 兜底返回 0 不返回 null |
| BR-10 | **跨域数据读取**：只允许调用对方 Service 或通过端口（`LectureQueryPort` / `UserLookupPort`）读取；**禁止注入他人 Mapper、禁止跨域 JOIN**，否则两个域的表结构互相锁死 |
| BR-11 | **逻辑删除**：所有业务表 `deleted TINYINT DEFAULT 0` + `@TableLogic`；唯一键不含 `deleted`，删除后标识不可复用（避免历史报名单指向歧义） |
| BR-12 | **审计字段**：`create_time` / `update_time` 由 MyBatis-Plus 自动填充；`update(wrapper)` 形式不触发填充，必须手工 set `update_time` |
| BR-13 | **参数校验**：DTO 上做声明式校验，错误统一 `40001`；分页 `pageSize` 上限 100 |
| BR-14 | **空值与脏码**：状态/角色解析使用 `ofNullable` 风格——脏码或空值返回 `null`，展示层降级、判定层保守失败（例如状态判不出时报名入口关闭），不允许整接口 500 |

---

## 7 非功能需求

| 编号 | 类别 | 要求 |
|---|---|---|
| NFR-01 | 性能 | 列表类接口分页返回，禁止全表返回；一页数据的关联信息用批量查询（`IN`）回填，避免 N+1；单接口 P95 响应 < 500ms（演示数据量级） |
| NFR-02 | 安全 | 密码 BCrypt 存储；JWT HS256，密钥 ≥ 32 字节，弱密钥启动即失败；登录失败不区分"用户不存在/密码错" |
| NFR-03 | 安全 | 注册接口不接受角色字段；越权操作在后端拦截，返回 4xxxx/2xxxx 明确错误码 |
| NFR-04 | 安全 | 不保留任何请求头身份兜底（`X-User-Id` / `X-User-Role`） |
| NFR-05 | 可靠性 | `/api/health` 可被 K8s 用作 readiness/liveness 探针；`server.shutdown: graceful` 保证滚动更新不掐断在途请求 |
| NFR-06 | 一致性 | 状态变更与状态日志在同一事务内提交；跨表写操作标注 `@Transactional(rollbackFor = Exception.class)` |
| NFR-07 | 可维护 | 跨域依赖使用端口（接口在使用方声明、提供方实现），编译期依赖单向、无环 |
| NFR-08 | 兼容 | JSON 中 `Long` 主键序列化为**字符串**（雪花 19 位超出 JS 安全整数）；时间格式 `yyyy-MM-dd HH:mm:ss` |
| NFR-09 | 可观测 | 关键写操作打 info 日志（含 id 与操作人）；异常由全局处理器统一转 `Result`，不向前端抛堆栈 |
| NFR-10 | 部署 | 镜像版本标签禁用 `latest`；真实密码只放 `.env` 与 `application-local.yml`（均已 gitignore） |

---

## 8 页面、路由与菜单

### 8.1 页面清单（19 个视图文件 = 18 个路由页面 + 1 个弹窗组件）

| 页面 | 文件 | 可见角色 | 状态 |
|---|---|---|---|
| 登录（含注册 / 忘记密码） | `views/Login.vue` | 公开 | ✅ |
| 工作台 | `views/Home.vue` | 1/2/3 | ✅ |
| 讲座列表 | `views/lecture/LectureList.vue` | 1/2/3 | ✅ |
| 讲座详情 | `views/lecture/LectureDetail.vue` | 1/2/3 | ✅ |
| 讲座表单 | `views/lecture/LectureForm.vue` | 2/3 | ✅ 弹窗组件，非独立路由 |
| 我的报名 | `views/registration/MyRegistration.vue` | 1/2/3 | ✅ |
| 报名详情 | `views/registration/RegistrationDetail.vue` | 1/2/3 | ✅ |
| 报名与候补管理 | `views/registration/WaitlistManage.vue` | 3 | ✅ 管理员跨讲座视角 |
| 签到核销 | `views/checkin/Checkin.vue` | 1/2/3 | ✅ 学生自助签到；主办方「选讲座 → 名单核销/听讲/未签到」三步式 |
| 统计 | `views/stats/Stats.vue` | 2/3 | ✅ |
| 我的评价 | `views/feedback/FeedbackMine.vue` | 1/2/3 | ✅ 三端各有可见范围 |
| 按人检索 | `views/query/DataQuery.vue` | 3 | ✅ 学号查参加、工号查举办 |
| 场地管理 | `views/venue/VenueList.vue` | 3 | ✅ |
| 座位查看 | `views/venue/SeatViewer.vue` | 3 | ✅ 只读，管理员不选座 |
| 选座位 | `views/venue/SeatPicker.vue` | 1 | ✅ 已占座位不可选 |
| 场地路线 | `views/venue/VenueGuide.vue` | 1/2/3 | ✅ 按所持座位计算出入口 |
| 密码重置审核 | `views/admin/PasswordReset.vue` | 3 | ✅ 审核通过后置初始密码 |
| 个人中心 | `views/profile/Profile.vue` | 1/2/3 | ✅ 含修改密码 |
| 404 | `views/NotFound.vue` | 公开 | ✅ |

> 讲座表单不是独立页面：它由讲座列表（新建/编辑）与讲座详情（编辑）以 `v-model` 方式调起，
> 因此不占路由。评价同样不建独立填写页，以 `components/FeedbackPanel.vue` 挂在讲座详情页；
> `FeedbackMine.vue` 只是"查看我收到的评价 / 我写过的评价"的列表页。

### 8.2 路由表

业务路由按域拆到 `router/modules/*.js`，由 `router/index.js` 用 `import.meta.glob` 自动汇总；**新增页面只改自己域的模块文件**，不动共享文件。`meta` 字段约定：`title` 菜单名、`group` 菜单分组、`roles` 可见角色码（`[1,2,3]`）、`hidden` 不进菜单但可访问、`public` 免登录。

| 路径 | name | meta | 归属 |
|---|---|---|---|
| `/login` | Login | 登录 / `public: true` | zjx |
| `/home` | Home | 工作台 / 概览 / `[1,2,3]` | zjx |
| `/lectures` | LectureList | 讲座列表 / 讲座 / `[1,2,3]` | zjx |
| `/lectures/:id` | LectureDetail | 讲座详情 / 讲座 / `hidden` | zjx |
| `/registrations` | MyRegistration | 我的报名 / 报名 / `[1]` | lhg |
| `/registrations/:id` | RegistrationDetail | 报名详情 / `hidden` / `[1,2,3]` | lhg |
| `/waitlist` | WaitlistManage | 报名与候补 / 报名 / `[3]` | lhg |
| `/checkin` | Checkin | 签到核销 / 签到 / `[1,2,3]` | lqk |
| `/stats` | Stats | 数据统计 / 统计 / `[2,3]` | lqk |
| `/feedbacks` | FeedbackMine | 我的评价 / 评价 / `[1,2,3]` | lqk |
| `/query` | DataQuery | 按人检索 / 数据 / `[3]` | zjx |
| `/venues` | VenueList | 场地管理 / 场地与座位 / `[3]` | lhg |
| `/venue-seats` | SeatViewer | 座位查看 / 场地与座位 / `[3]` | lhg |
| `/seats` | SeatPicker | 选座位 / 场地与座位 / `[1]` | lhg |
| `/routes` | VenueGuide | 场地路线 / 场地与座位 / `[1,2,3]` | lhg |
| `/admin/password-resets` | PasswordReset | 密码重置审核 / 系统管理 / `[3]` | zjx |
| `/profile` | Profile | 个人中心 / 账号 / `hidden` | lqk |
| `/:pathMatch(.*)*` | NotFound | 页面不存在 / `public: true` | zjx |

> 路径统一用复数形式 `/lectures`、`/registrations`，与后端接口风格一致。
> 这不是美观问题：报名页已有 `router.push('/lectures/' + lectureId)` 的跳转，
> 前端路由若改成 `/lecture/detail/:id`，两处必然对不上，留下死链。

### 8.3 复用组件（8 个）

| 组件 | owner | 契约 |
|---|---|---|
| `SearchBar.vue` | zjx | props 字段配置；emit `search` / `reset`；`extra` 插槽放右侧动作 |
| `StatusTag.vue` | zjx | 按业务状态映射颜色，`kind` 切换讲座状态（数字码）与报名状态（枚举名）两套字典 |
| `PaginationTable.vue` | lhg | 分页表格，**具名插槽**渲染列；错误态整体替换为 `el-result` + 重试 |
| `FormDialog.vue` | lhg | 新增/编辑复用，`mode` 控制标题，提交中禁止关闭 |
| `SeatMapBoard.vue` | lhg | 座位图渲染，按 `venue_seat.rowNo/colNo` 定位、按区域的 `zoneGap` 留白；只读/可选/只选三种模式 |
| `StatCard.vue` | lqk | 统计卡片（数值 + 环比），无 emit |
| `EmptyState.vue` | lqk | 空数据 / 加载中 / 错误三态占位 |
| `FeedbackPanel.vue` | lqk | 讲座评价面板，自包含列表与提交表单，挂在讲座详情页 |


### 8.4 交互约定

1. 请求统一走 `api/request.js`，页面禁止直接 `import axios`；响应拦截器解包 `Result`，页面直接拿业务数据。
2. 列表页必须实现「加载中 / 空数据 / 错误」三态；提交按钮必须防重复点击。
3. `10003`（凭证无效）与 `40003`（未登录）统一踢回登录页，清 store；`40004` 提示无权限。
4. 前端比较主键时注意是**字符串**（见 NFR-08），不要用 `===` 与数字比较。

---

## 9 接口需求

### 9.1 统一约定

| 项 | 约定 |
|---|---|
| 前缀 | `server.servlet.context-path = /api`，后端映射路径**不重复写 `/api`** |
| 响应体 | `Result<T>{code, msg, data}`，成功 `code = 0` |
| 分页响应 | `PageVO<T>{records, total, page, pageSize}`；入参 `page`（从 1 起）、`pageSize`（默认 10，上限 100） |
| 鉴权 | 请求头 `Authorization: Bearer <token>`；白名单：`/auth/login`、`/auth/register`、`/auth/password-reset`、`/auth/password-reset/latest`、`/health`、`/doc.html`、`/v3/api-docs`、静态资源、`/error` |
| 主键 | `BIGINT` 雪花，JSON 中为字符串 |
| 时间 | `DATETIME`，JSON `yyyy-MM-dd HH:mm:ss` |
| 文档 | Knife4j：`http://localhost:8080/api/doc.html` |

### 9.2 接口清单（共 66 个）

> **导出快照**：`docs/api-doc/openapi.json`（2026-12-10 00:52 导出，27 个路径 / 37 个操作）为**旧快照**：
> 之后新增了场地（12）、座位（4）、路线、按人检索（3）、可视化统计（4）、忘记密码（5）、我的评价（1），
> 现共 **66 个操作**，以代码注解 `@(Get|Post|Put|Patch|Delete)Mapping` 的统计为准。
> 本节如有出入以代码为准并回改本节；导出快照需在环境起来后重新导出才会同步。

**账号与权限（zjx，13 个）**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| POST | `/auth/register` | 公开 | 学生注册 |
| POST | `/auth/login` | 公开 | 登录，返回 `{token, tokenType, expiresIn, userInfo}` |
| GET | `/auth/me` | 登录 | 当前用户信息 |
| PUT | `/auth/me` | 登录 | 修改本人资料 |
| PUT | `/auth/password` | 登录 | 修改密码 |
| POST | `/auth/logout` | 登录 | 退出（前端清 token） |
| POST | `/auth/password-reset` | 公开 | 学生提交忘记密码申请（学号 + 说明），落 `password_reset_request` 待审 |
| GET | `/auth/password-reset/latest` | 公开 | 查本人最近一次申请的状态，供登录页提示"处理中 / 已重置 / 被驳回" |
| GET | `/users/password-resets` | 管理员 | 申请分页（按状态筛选），管理员改密的工作台入口 |
| POST | `/users/password-resets/{id}/approve` | 管理员 | 通过：把账号密码重置为初始密码并把申请置为已处理 |
| POST | `/users/password-resets/{id}/reject` | 管理员 | 驳回并记录理由，学生侧可见 |
| GET | `/users` | 管理员 | 用户分页（关键字 / 角色 / 状态） |
| PATCH | `/users/{id}/status` | 管理员 | 启用 / 禁用 |

**讲座（zjx，6 个）**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/lectures` | 登录 | 分页 + 关键字 / 状态 / 日期区间 / 主办方筛选 |
| GET | `/lectures/{id}` | 登录 | 详情（含当前用户可见的签到码、可编辑标记） |
| POST | `/lectures` | 主办方 / 管理员 | 创建（落库为草稿） |
| PUT | `/lectures/{id}` | 主办方（本人）/ 管理员 | 编辑 |
| PATCH | `/lectures/{id}/status` | 主办方（本人）/ 管理员 | 状态流转 |
| DELETE | `/lectures/{id}` | 主办方（本人）/ 管理员 | 删除（仅草稿） |

**讲座分类（zjx，4 个）**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/categories` | 登录 | 分类列表，用一次 `GROUP BY` 附带 `lectureCount`，不逐条 count |
| POST | `/categories` | 管理员 | 新建；`code` 限 `^[A-Z][A-Z0-9_]*$`，重复返回 11007 |
| PUT | `/categories/{id}` | 管理员 | 改名 / 排序 / 描述；**刻意不允许改 `code`**，否则历史讲座与前端写死的枚举会失去对应 |
| DELETE | `/categories/{id}` | 管理员 | 删除；仍被讲座引用时返回 11006，而不是让物理外键报一个含糊的 40002 |

> `lecture.categoryId` 的 `0` 是**哨兵值**，不是真实 ID：查询时 `categoryId=0` 表示"筛选未分类"（`IS NULL`），
> 更新时 `categoryId=0` 表示"清空分类"（`SET NULL`）。这样避开 `null` 已被"不修改该字段"占用的语义冲突。

**报名（lhg，9 个）**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| POST | `/lectures/{lectureId}/registrations` | 登录 | 报名（满则转候补） |
| DELETE | `/registrations/{id}` | 本人 | 取消报名 |
| GET | `/registrations/mine` | 登录 | 我的报名（分页） |
| GET | `/registrations/{id}` | 本人 / 管理员 | 报名详情 + 状态时间线 |
| GET | `/lectures/{lectureId}/registrations` | 主办方 / 管理员 | 某讲座报名列表 |
| PATCH | `/registrations/{id}/approve` | 主办方 / 管理员 | 审核 |
| PATCH | `/registrations/{id}/promote` | 主办方 / 管理员 | 候补转正 |
| GET | `/registrations/waitlist` | 登录 | 候补队列（按队号正序） |
| PATCH | `/registrations/{id}/cancel` | 主办方 / 管理员 | 未签到取消 |

**签到 / 评价 / 统计（lqk，9 个）**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| POST | `/checkins` | 登录 | 签到核销 |
| POST | `/checkins/batch` | 主办方 / 管理员 | 批量核销 |
| GET | `/checkins` | 仅主办方 / 管理员 | 签到记录分页。**不对学生开放**：返回行含他人 `registrationId` 与 `operatorId`，开放即越权读取；学生查本人签到请走报名详情。可按 `lectureId` 或 `userId` 过滤，后者经报名只读端口把用户映射成报名单 ID 再下推 `IN` |
| PATCH | `/registrations/{id}/attended` | 主办方 / 管理员 | 标记已听讲 |
| POST | `/feedbacks` | 登录 | 提交评价 |
| GET | `/feedbacks` | 登录 | 讲座评价列表（分页） |
| GET | `/feedbacks/mine` | 登录 | 我的评价：学生看自己写过的，主办方看自己讲座收到的 |
| GET | `/stats/attendance-rate` | 主办方 / 管理员 | 到场率 |
| GET | `/stats/lectures/{id}` | 主办方 / 管理员 | 单场统计 |
| GET | `/stats/overview` | 主办方 / 管理员 | 总览统计 |

**场地 / 座位 / 路线（lhg，16 个）**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/venues` | 登录 | 场地列表；**主办方只能拿到 `status=1`（空闲）的场地**，这是"老师只能选未使用教室"的落点 |
| GET | `/venues/{id}` | 登录 | 场地详情（含 `gridRows/gridCols`），路线页靠它兜底拿网格信息 |
| POST | `/venues` | 管理员 | 新建场地 |
| PUT | `/venues/{id}` | 管理员 | 编辑场地（容量、行列、区域留白） |
| PATCH | `/venues/{id}/status` | 仅管理员 | 三态切换：1 空闲 / 2 使用中 / 3 检修中。**主办方调用直接 40004** |
| DELETE | `/venues/{id}` | 管理员 | 删除场地 |
| GET | `/venues/{id}/seats` | 登录 | 某场地座位图。返回每个座位的 `status`（1 可选 / 0 停用）与 `occupied`（是否已被本场讲座的某张报名单占走）。**已占座位不是靠改 `venue_seat.status` 实现的**，而是查 `registration.seat_no`，否则同一教室换了讲座就永远选不动了 |
| GET | `/lectures/{lectureId}/seats` | 登录 | 某讲座的座位视图，与 `venue_seat` 现有占位合并 |
| POST | `/lectures/{lectureId}/seats` | 学生 | 选座：**先 `UPDATE ... WHERE status=0` 抢占，再回读**，影响行数为 0 说明已被抢，返回 `40001` + "手慢了，座位 A-12 刚被其他同学选走"，不会两个学生拿到同一个座位 |
| POST | `/lectures/{lectureId}/seats/random` | 学生 | 随机分配一个仍空闲的座位 |
| DELETE | `/lectures/{lectureId}/seats` | 学生 | 释放本人座位 |
| GET | `/venues/{id}/routes` | 登录 | 场地级路线（疏散 / 洗手间） |
| GET | `/venues/lectures/{lectureId}/routes` | 登录 | 讲座级路线，未绑定座位时给出场地通用路线 |
| GET | `/venues/lectures/{lectureId}/seat-route` | 登录 | **按本人座位计算的入场 / 出场路线**：起点固定为最近的门，经座位行通道到座位；出场走反向最近的出口。不同座位结果不同 |
| PUT | `/venues/lectures/{lectureId}` | 主办方 / 管理员 | 讲座绑定场地 |
| GET | `/venues/lectures/{lectureId}` | 登录 | 查讲座已绑定的场地 |

**按人检索（zjx，3 个）**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/query/student-lectures` | 管理员 | 学号 → 该生参加过哪些讲座（报名 / 签到 / 评价三态合并） |
| GET | `/query/organizer-lectures` | 管理员 | 工号 → 该主办方办过哪些讲座及其到场率 |
| GET | `/query/users` | 管理员 | 按姓名 / 学号 / 工号模糊检索用户 |

**可视化统计（lqk，4 个）**

| 方法 | 路径 | 权限 | 说明 |
|---|---|---|---|
| GET | `/stats/visual/status-distribution` | 主办方 / 管理员 | 报名状态分布（饼图） |
| GET | `/stats/visual/checkin-by-lecture` | 主办方 / 管理员 | 单讲座签到趋势（折线） |
| GET | `/stats/visual/venue-usage` | 主办方 / 管理员 | 场地使用率（柱状）：已用场次 / 总场次 |
| GET | `/stats/visual/checkin-hourly` | 主办方 / 管理员 | 按小时签到分布，用来定位"开场前 10 分钟挤兑" |

**运维（zjx，1 个）**：`GET /health`（公开，供探针）

### 9.3 错误码

| 段 | 用途 | 取值 |
|---|---|---|
| `0` | 成功 | — |
| `400xx` | 通用 | `40001` 参数校验失败、`40002` 系统繁忙、`40003` 未登录、`40004` 无权限、`40005` 资源不存在、`40006` 方法不支持 |
| `10xxx` | 账号与讲座 | `10001` 用户名或密码错误、`10002` 账号被禁用、`10003` 凭证无效、`10004` 原密码不正确、`10005` 用户不存在、`10006` 用户名已存在、`10007` 学号已注册、`11001` 讲座不存在、`11002` 讲座状态不允许该操作、`11003` 时间冲突、`11004` 已有报名不能删除、`11005` 讲座分类不存在、`11006` 该分类下还有讲座不能删除、`11007` 分类编码已存在 |
| `20xxx` | 报名与名额 | `20001` 报名状态不允许该操作、`20002` 报名单不存在、`20003` 重复报名、`20004` 讲座未开放或已截止、`20005` 名额已满、`20006` 仅管理员或主讲人可执行、`20007` 候补队列为空、`20008` 不在候补状态、`20009` 讲座尚未结束、`20010` 未登录 |
| `30xxx` | 签到核销 | `30001` 签到码无效、`30002` 已签到、`30003` 不在签到时间窗、`30004` 尚未报名 |
| `31xxx` | 评价 | `31001` 已评价、`31002` 未听讲不能评价、`31003` 评分越界 |
| `32xxx` | 统计 | `32001` 时间范围不合法 |

> `20xxx` 的取值以 `registration.support.RegistrationErrorCodes` 的实际实现为准，`ResultCode` 中的同名常量已与其对齐（两处必须同值，改一处要同步另一处）。

### 9.4 跨域端口

| 端口 | 声明方 | 实现方 | 用途 |
|---|---|---|---|
| `LectureQueryPort` | registration | lecture（`LectureQueryAdapter`） | 报名侧取讲座最小信息、批量回填标题、查待判未签到的讲座 |
| `UserLookupPort` | lecture | auth（`UserLookupAdapter`） | 讲座列表回填主办方姓名 |

端口只返回 `LectureBrief` 这类最小视图，不返回对方 Entity；`LectureBrief.status` 是枚举名字符串，转换在适配层完成（`LectureStatus.ofNullable(code).name()`），漏转换会导致报名入口被永久判为"未开放"且不报错。

---

## 10 需求追踪矩阵

| 需求 | 接口 | 页面 | owner | 状态 |
|---|---|---|---|---|
| FR-A01～A07 | `/auth/*` | 登录、个人中心（含改密） | zjx | ✅ |
| FR-A08 | `/auth/logout` | 顶栏退出 | zjx | ✅ |
| FR-A09、A10 | `/users*`、拦截器 | 无页面（Knife4j 演示） | zjx | ✅ |
| FR-L01～L08 | `/lectures*` | 讲座列表 / 详情 / 表单弹窗 | zjx | ✅ |
| FR-R01～R09 | `/registrations*`、`/lectures/{id}/registrations` | 我的报名 / 报名详情 / 候补管理 | lhg | ✅ |
| FR-C01～C04 | `/checkins*`、`/registrations/{id}/attended` | 签到核销 | lqk | ✅ |
| FR-F01～F03 | `/feedbacks*` | 讲座详情内评价面板 | lqk | ✅ |
| FR-S01～S03 | `/stats/*` | 数据统计 | lqk | ✅ |
| FR-O01 | `/health` | 无 | zjx | ✅ |
| FR-O02 | compose + `k8s/*.yaml` | 无 | 全员 | 🟡 容器化 ✅ / K8s 未集群验证 |
| FR-O03～O04 | — | — | 全员 | ⬜ |

---

## 11 验收用例

主流程（P）、异常分支（E）、越权（A）三类，与 `docs/api-test/registration.http` 及后续合并的集合一一对应。

| 编号 | 类型 | 场景 | 期望 |
|---|---|---|---|
| UC-01 | P | 学生注册 → 登录 | `code=0`，返回 token 与 `userInfo.roleCode=1` |
| UC-02 | P | 主办方创建讲座 → 发布 | 状态 `0→1`，返回 8 位签到码 |
| UC-03 | P | 学生报名有名额的讲座 | `REGISTERED`，占用名额 |
| UC-04 | P | 学生报名名额已满的讲座 | `WAITLISTED`，队号 +1 |
| UC-05 | P | 已报名用户取消 → 队首转正 | 取消方 `CANCELLED`，队首 `REGISTERED`，同事务 |
| UC-06 | P | 主办方核销签到 → 标记已听讲 → 学生评价 | `CHECKED_IN → ATTENDED → EVALUATED`，每步都有 `status_log` |
| UC-07 | E | 报名草稿 / 已结束讲座 | `20004` 讲座未开放或已截止 |
| UC-08 | E | 重复报名同一讲座 | `20003` 重复报名 |
| UC-09 | A | 学生调用「某讲座报名列表」 | `20006` 仅管理员或主讲人可执行 |
| UC-10 | A | 学生取消他人报名 | `20006` |
| UC-11 | A | 注册请求体携带 `roleCode=3` | 落库仍为 `1`（服务端忽略该字段） |
| UC-12 | A | 无 token / 篡改 token 访问受保护接口 | `40003` / `10003` |
| UC-13 | E | 讲座状态回退（`PUBLISHED→DRAFT`） | `11002` 状态不允许 |
| UC-14 | E | 讲座结束后未签到用户 | 定时任务或管理员触发后转 `NO_SHOW`，且**不补位** |

---

## 12 范围外

| 项 | 原因 |
|---|---|
| 短信 / 邮件通知、二维码生成 | 课程未要求，且需外部服务凭证 |
| 讲座签到码的动态刷新（每分钟轮换） | 增加演示复杂度，且与"可转发风险"的收益不成比例 |
| 用户管理独立前端页面 | 界面由 `Role` 三类共用，管理员操作频率低，走 Knife4j 演示即可（评审可现场操作） |
| 多角色 / 权限点（RBAC 细粒度） | 单角色模型已覆盖业务场景，见 3.1 |
| 历史数据迁移、报表导出 | 无存量系统，无迁移需求 |
| 生产级监控（Prometheus / 日志中心） | 课程范围到 K8s + 探针 + HPA 为止 |

---

## 13 遗留问题与风险

| 编号 | 问题 | 影响 | 处理 |
|---|---|---|---|
| R-01 | `20xxx` 错误码在 `ResultCode` 与 `RegistrationErrorCodes` 两处定义（当前取值一致） | 改一处忘另一处会导致文档与返回码不符 | 已对齐取值并加注释；M5 统一收敛到 `ResultCode`，报名域常量改为引用 |
| R-02 | ~~`feat/lqk-checkin` 的 `CurrentUserResolver` 保留请求头兜底~~ | 持学生 token 加 `X-User-Role: ADMIN` 即可越权 | **已解决**：4fa884e 删除该解析器，签到/评价/统计统一走 `common.UserContext`，不读请求头身份 |
| R-03 | ~~`feat/lqk-checkin` 写链路未闭环~~ | 签到、评价主流程后半段曾因端口无实现类返回 40002 | **已解决**：`registration/support/` 下补 `RegistrationReadPortAdapter`、`RegistrationTransitionPortAdapter`，2026-12-09 全链路实测通过（`status=EVALUATED`，`status_log` 四条完整） |
| R-04 | ~~种子数据 2002 标注"名额已满"，但只种了 3 条候补、没有 `REGISTERED` 记录~~ | 演示"名额已满"时页面仍显示剩余名额，叙事不自洽 | **已解决**：2002 改为容量 2 + 2 正式 + 1 候补，状态同步为进行中；同时补齐 3007/3010 断链状态日志（15→28 条） |
| R-05 | 本机 MySQL 为 9.7.1，基线容器为 8.0.40 | 本机验证通过的新语法搬进容器可能失败 | DDL 只用 8.0 已有特性；容器化后再跑一遍冒烟（已完成：容器内建库 + 种子导入 + 中文 HEX 校验通过） |
| R-06 | 登录接口无失败次数限制 | 暴力破解成本低 | 课程范围内接受，报告中列入"已知限制" |
| R-07 | 批量核销的"部分成功"语义不成立 | `transit` 标 `Propagation.MANDATORY`，某条在写库阶段抛异常会把外层事务标记 rollback-only，循环内 `catch` 阻止不了整体回滚 | 当前靠写前充分前置校验规避，并发下仍可能整批回滚；彻底修法是把每条核销拆到 `REQUIRES_NEW`，列为 M5 候选改动 |
| R-08 | ~~K8s PV/PVC 的 Bound 状态未在真实集群验证~~ | 当时清单三项严格对齐，但本机无可用集群上下文 | **已解决**：2026-12-10 在 Docker Desktop 内置 K8s（kind 单节点 v1.36.1）实测，PV/PVC 均 `Bound`（Retain 策略），删 Pod 重建后数据逐项一致，见 `evidence/03-k8s-deploy/05-storage.txt` 与 `19-sts-pod-recreate.txt` |
| R-09 | 跨模块用户只读端口未就绪 | `CheckinRecordVO.userName`、`RegistrationVO.userName` 恒为 `null`，列表"学生"列为空 | VO 与 Service 注释均已注明；如需显示需新增 `UserLookupPort` 实现，属可选增强 |

---

> 本文与代码不一致时以代码为准，但必须**当天**回写本文并说明原因——评审会拿文档与 Knife4j、与 Git 提交对照看。
