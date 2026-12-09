# GLOSSARY —— lecture-sign-platform 术语表

> 用途：三个人在代码、SQL、文档、答辩里对同一件事用同一个词。
> 出现分歧时**以本文件为准**，改动需 PR。
>
> 最后更新：2026-12-09

---

## 一、角色

| 术语 | 英文 / 代码值 | 定义 | 禁止说法 |
|---|---|---|---|
| 学生 | `STUDENT` / `role_code = 1` | 可报名、签到、评价的普通用户 | 普通用户、用户（含义太宽） |
| 主办方 | `ORGANIZER` / `role_code = 2` | 发布讲座、核销签到、查看本讲座统计 | **老师**（老师可能是管理员，角色与身份不是一回事）、主讲人（主讲人是讲座属性，不是账号角色） |
| 管理员 | `ADMIN` / `role_code = 3` | 全局管理：账号启停、强制取消报名、归档讲座 | 超级管理员 |

⚠️ 角色**只有三个**。代码里出现 `TEACHER` 是错的（历史遗留，已在 lhg 的分支修正）。

---

## 二、讲座

| 术语 | 字段 / 代码 | 定义 |
|---|---|---|
| 讲座 | `lecture` | 一场可报名的活动实体 |
| 分类 | `lecture.category_id` → `lecture_category` | 学术 / 就业创业 / 校园文化 / 技术分享 / 生活健康 / 其他，共 6 类 |
| 名额 | `lecture.capacity` | 可正取的最大人数。**`0` 或 `<0` 表示不限名额**，不是"没有名额" |
| 签到码 | `lecture.sign_code` | 发布（`PUBLISHED`）时生成，用于现场核销。未发布时为 `NULL` |
| 主讲人 | `lecture.speaker` | 讲课的人，**只是讲座字段，不是账号** |
| 资料 | `lecture_material` | 讲座的 PPT / 录播 / 文档 / 外链。`visible_after_checkin = 1` 表示仅签到后可见 |

### 讲座状态（`LectureStatus`，6 态，存 int code）

| 顺序 | 枚举 | code | 含义 | 是否可报名 |
|---|---|---|---|---|
| 1 | `DRAFT` | 0 | 草稿，未发布 | ❌ |
| 2 | `PUBLISHED` | 1 | 已发布，报名开放 | ✅ |
| 3 | `CLOSED` | 2 | 报名已截止（名额满或到截止时间） | ❌ |
| 4 | `ONGOING` | 3 | 进行中，可现场签到 | ❌ |
| 5 | `FINISHED` | 4 | 已结束 | ❌ |
| 6 | `ARCHIVED` | 5 | 已归档，不再出现在默认列表 | ❌ |

⚠️ **code 即对外契约，已入库的 0~5 不得重排**，新增状态只能往后追加。
⚠️ `CANCELLED` 已从讲座状态中删除——取消的语义由「逻辑删除 + 归档」承担。

---

## 三、报名（最容易口径不一致的一组）

| 术语 | 字段 / 代码 | 定义 | 易错点 |
|---|---|---|---|
| 报名单 | `registration` | 一个用户对一场讲座的报名记录。**唯一键 `(lecture_id, user_id)`** | 不是"一次报名行为"，是"一条持续存在的记录" |
| 正取 | 状态 `REGISTERED` | 已获得名额，**占名额** | 也叫"已报名"，但答辩统一说"正取" |
| 候补 | 状态 `WAITLISTED` | 名额已满时排队，**不占名额**，`queue_no` 从 1 开始 | 不是"等待审核"，不需要人工审核 |
| 候补序号 | `registration.queue_no` | 候补队列中的位置，`1` 为队首；转正后置 `NULL` | 转正后必须置 NULL，否则队列计算会重复计数 |
| 占名额 | 状态 ∈ `REGISTERED / CHECKED_IN / ATTENDED / EVALUATED` | 判定"名额是否已满"的唯一口径 | **`WAITLISTED / CANCELLED / NO_SHOW / ARCHIVED` 不占** |
| 名额已满 | — | `占名额的人数 >= lecture.capacity`（且 `capacity > 0`） | `capacity = 0` 表示不限，**不是**"满了" |
| 转正 | `WAITLISTED → REGISTERED` | 有人取消、名额释放后，队首候补自动升为正取 | 必须同时清空 `queue_no` 并向前补位 |
| 复活 | `CANCELLED → REGISTERED` | 用户取消后重新报名，**复用原记录**，不新插一条 | 因为唯一键不允许同一讲座两条记录 |

### 报名单状态（`RegistrationStatus`，8 态，存 **VARCHAR 枚举名**）

| 枚举 | 含义 | 是否占名额 | 是否终态 |
|---|---|---|---|
| `REGISTERED` | 正取，已报名 | ✅ | ❌ |
| `WAITLISTED` | 候补中 | ❌ | ❌ |
| `CHECKED_IN` | 已签到 | ✅ | ❌ |
| `ATTENDED` | 已听讲（签到后讲座结束） | ✅ | ❌ |
| `EVALUATED` | 已评价 | ✅ | ❌ |
| `NO_SHOW` | 未到场（讲座结束仍未签到） | ❌ | ✅ |
| `CANCELLED` | 用户主动取消 | ❌ | ❌（可复活） |
| `ARCHIVED` | 已归档 | ❌ | ✅ |

⚠️ **报名状态存字符串，讲座状态存数字**。这是有意的，不是疏漏：
报名状态要在 SQL 里手写（`WHERE status IN ('REGISTERED', ...)`），可读性优先；
讲座状态只通过枚举比较，数字更省空间。答辩被问时按此解释。

⚠️ 英文 `EVALUATED` 对应中文"**已评价**"，不是"已评估/已审核"。

---

## 四、签到与评价

| 术语 | 字段 / 代码 | 定义 |
|---|---|---|
| 签到 | `checkin_record` | 用签到码核销，一条报名单最多一条签到记录（`uk_registration`） |
| 自助签到 | `checkin_method = 1` | 学生自己扫码/输入签到码，`operator_id` 为 `NULL` |
| 手动核销 | `checkin_method = 2` | 主办方/管理员代为核销，`operator_id` 必填 |
| 批量核销 | `checkin_method = 3` | 主办方一次性勾选多人核销 |
| 未到场 | `NO_SHOW` | 讲座结束后仍未签到，由定时任务（CronJob）批量标记 |
| 评价 | `feedback` | 一条报名单最多一条评价（`uk_registration`），评分 1~5 |
| 匿名评价 | `feedback.anonymous = 1` | 列表不展示评价人姓名，但后台仍能追溯到 `registration_id` |

---

## 五、日志（两套，职责不同，不要混说）

| 术语 | 表 | 谁写 | 记录什么 | 能否修改 |
|---|---|---|---|---|
| **状态日志** | `status_log` | `RegistrationStateMachine.transit()` | 报名单状态**每一次流转**：`from_status → to_status`、操作人、备注 | 应用层不提供修改接口；表本身未加触发器 |
| **操作日志** | `operation_log` | 管理端 Service | **人做了什么管理动作**：启停账号、强制取消、关闭讲座、归档 | ❌ 触发器 `trg_operation_log_no_update/delete` 强制拒绝 |
| **登录日志** | `login_log` | 登录接口 | 每次登录尝试（成功/失败）、IP、UA | ❌ 触发器强制拒绝 |

⚠️ **一句话区分**：`status_log` 记「这张报名单经历了什么」，`operation_log` 记「这个人做了什么」。
答辩被问"为什么两套日志"时用这句话回答。

---

## 六、通用约定

| 术语 | 定义 |
|---|---|
| 逻辑删除 | `deleted = 1` 表示已删除，行仍在表里。**所有业务查询必须带 `deleted = 0`**（MyBatis-Plus `@TableLogic` 自动加） |
| 域 | 一个人的负责范围：`auth` + `lecture`（zjx）、`registration`（lhg）、`checkin` + `feedback` + `stats`（lqk） |
| **域内** | 同一 owner 的表之间，建**物理外键** |
| **跨域** | 不同 owner 的表之间，**只写逻辑外键**（注释说明指向，不建约束） |
| 共享文件 | 只能由 owner 改的文件：`pom.xml`、`package.json`、`common/*`、`router/index.js`、`MainLayout.vue`、`application.yml` |
| 分片 | `database/modules/` 下按 owner 拆的建表脚本，总装成 `schema.sql` |
| 骨架 | `main` 分支上已合入的基础设施（Result、枚举、拦截器、布局） |

---

## 七、数据量口径

| 术语 | 定义 |
|---|---|
| 种子数据 | `database/seed.sql`，约 150 行，用于功能演示，ID 都很小（1001~1010、2001~2010、3001~3014、4001~4010…） |
| 批量数据 | `database/data-gen/bulk-100w.sql` 生成，**约 133 万行**，用于高级数据库课演示 |
| ID 段 | 批量数据的 ID 集中在高位（300000001+、5000001+、1000001+…），与种子数据不冲突，可按范围清理 |

⚠️ **"100 万条"指核心业务表合计**，不是单表。当前分布：登录日志 40 万、报名 50 万、状态日志 20 万、其余约 23 万。
