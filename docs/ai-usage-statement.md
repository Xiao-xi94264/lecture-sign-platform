# AI 使用说明

> 课程要求如实记录 AI 辅助的环节与人工把关边界。本文件按人分节，每节由本人填写后汇总，**不代填他人内容**。
>
> 全文贯穿一条原则：**AI 生成的代码一律经人工对照契约核对、经编译/构建校验；运行证据必须来自本机真实输出，不伪造截图与日志。**

## 0. 汇总

| 成员 | 节 | 状态 |
|---|---|---|
| zjx | 第 1 节 | ✅ 已完稿 |
| lhg | 第 2 节 | ⚠ 待本人补充（AI 工具与复核清单） |
| lqk | 第 3 节 | ✅ 已完稿（原 `ai-usage-statement-lqk.md` 并入） |

使用的 AI 工具：**WorkBuddy（Agent 模式）**，模型 DeepSeek-V4.1-Flash。三人各自独立使用，无共享账号。

---

## 1. zjx 负责章节

### 1.1 分工定位

我是组长，负责用户与会话域、讲座与分类域、`common` 公共层、全部容器与 K8s 基础设施、以及文档总装与验收。AI 在本项目中承担的角色是**方案设计、代码检查、证据采集脚本编写、文档整理**——不是"代写整份作业"。

### 1.2 使用的工具与环节

| 环节 | AI 辅助内容 | 人工复核 / 校验 |
|---|---|---|
| 需求与方案 | 协助把四门课（JavaWeb / MVVM / Docker / 高级数据库）的验收点拆成 `requirements.md` 与六阶段执行计划；协助起草 `adr/0001`~`0003` 的取舍论证 | 每条验收点人工对照课程要求原文确认；ADR 的每个「否决方案」都由我判断是否真的不可接受，不采用 AI 给的默认理由 |
| 数据库设计 | 协助生成 `01_zjx_user_lecture.sql`、`04_zjx_audit_notify.sql` 的 DDL 与种子骨架；协助写 `schema.sql` 总装脚本 | 逐字段核对类型/可空/默认值；**库名混合大小写**（`LectureSignPlatform`）这一硬约束由我在 DataGrip 里实测 `lower_case_table_names` 后确定；`seed` 改用手写固定 ID 而非雪花 ID，便于跨分片引用 |
| 后端骨架 | 生成 `auth`/`lecture` 两域的实体、Mapper、DTO、VO、Service、Controller 骨架；生成 `common` 层的 `Result`/`ResultCode`/`JwtUtil`/`JacksonConfig` | 错误码段位（10xxx 用户 / 11xxx 讲座 / 20xxx 报名 / 30xxx 签到 / 31xxx 评价 / 32xxx 统计）由我统一分配并写进 `ResultCode`，AI 不得跨段；`JacksonConfig` 的 `Long → String` 是我在浏览器里发现 ID 末位被抹平后要求加的 |
| 前端实现 | 生成页面骨架与 `api` 封装 | 路由 `meta.roles` 数字码与后端 `Role` 枚举双处对齐；`request.js` 的统一拦截器由我定 token 存取与 401 跳转策略 |
| 容器 | 生成 `backend/Dockerfile` 多阶段构建、`.dockerignore` | 镜像从 GB 级压到 542MB 是实测结果，不是估算；首次构建 30 分钟卡在拉基础镜像，换阿里云 Maven 源后降到 4m09s |
| K8s | 生成 12 类资源清单骨架 | **每一类都在真实集群 applied 过**。`10-mysql-deploy` 被我改成 `10-mysql-statefulset`，理由是 Deployment + 手工 PVC 在 Pod 重建时卷绑定不稳定，实测确认 StatefulSet 的 `volumeClaimTemplates` 才会稳定生成同名 PVC |
| 证据采集 | 编写 `evidence/**/collect-*.sh` 采集脚本，保证可重跑、可复现 | 脚本里每条结论都对应一条真实命令输出；发现过 5 处 AI 初稿的错误结论，全部按实测改正（见 1.4） |
| 文档总装 | 合并三人的 `-lqk` 副本、刷新 `api-doc`、汇总证据索引 | 他人负责的章节不代填，缺的内容标注「待本人补充」 |

### 1.3 人工把关的边界

- **不代填他人内容**：`contribution-table.md` 中 lhg/lqk 的业务域描述取自他们自己的草案；lhg 尚未写出的 AI 使用说明（第 2 节）只列待填字段，不代述。三人的学号均由本人提供，不由 AI 推测（zjx `2400770068`、lhg `2400770080`、lqk `2400770056`）。
- **不伪造运行证据**：所有 `evidence/**/*.txt` 都是本机命令的真实输出。截图缺失的条目明确写「未留存」并说明原因，不拿旧图充数。
- **数字必须可复算**：贡献表里的提交数来自 `git shortlog`，答辩时老师可当场复跑。
- **自己发现的错必须自己改**：项目文档里原有「kindnet 不支持 NetworkPolicy」的结论，被我实测推翻并改正——这类"文档写错了"的修正全部留痕在 `evidence/03-k8s-deploy/16-networkpolicy-enforcement.txt`。

### 1.4 AI 出错、由人工纠正的具体案例

这一节是本节最有价值的部分，说明 AI 输出确实需要人把关：

| # | AI 的初稿结论 | 实测结果 | 处理 |
|---|---|---|---|
| 1 | 「延迟关联能大幅减少扫描行数」 | 扫描行数几乎没变，真机制是**把 40 万次回表压成 20 次** | 改写 `database/evidence/01-index-optimization.md` |
| 2 | 「加了索引一定更快」 | 深分页场景强制走新索引 **1154ms，比不加索引的 540ms 更慢** | 保留反例，并在文档里写清为什么 |
| 3 | 「`kubectl drain --dry-run=server` 能验证 PDB」 | 它只打印计划，**不执行 PDB 判定** | 改用 Eviction API：allowed=0 → 429 拒绝，allowed=1 → 201 放行 |
| 4 | 「kindnet 不支持 NetworkPolicy，策略只是声明」 | 实测策略**确实在执行**，同镜像只换标签即从 BLOCKED 变 CONNECTED | 改正清单注释，并补三组对照实验证据 |
| 5 | 「NetworkPolicy 补上 ingress-nginx 就够了」 | 归档 CronJob 也被拦，Job 永远停在「开始归档」且无任何报错 | 白名单补第三项，并把这个"静默失败"写进故障记录 |

### 1.5 未使用 AI 的部分

- 三个人的 Git 协作（分支、`--no-ff` 合并、推送）由各自手动执行。
- 数据库连接、账号密码、`.env` 的实际取值由我在本机配置，未交给 AI 生成。
- 对 lhg / lqk 的代码只做只读核对与契约确认，未让 AI 代为修改他们的域。

---

## 2. lhg 负责章节

> ⚠ **本节待 lhg 本人补充**。以下为需要填写的字段，不代填内容。

需填：

1. 使用了哪个 AI 工具、在哪些环节使用（建议覆盖：报名域后端、状态机、前端三个页面、`frontend/Dockerfile`、K8s 编排清单）。
2. 每个环节人工复核了什么（建议至少说明：并发控制方案的选型依据、`RegistrationStateMachine.ALLOWED` 流转表是否逐条核对、`status_log` 写入时机）。
3. AI 出错、由你纠正的具体案例（至少 1 条，这一项是评分点）。
4. 哪些部分明确未使用 AI。

已知可由仓库核实的客观事实（供本人引用，非 AI 代述）：

- 6 条非 merge 提交：`787605e`（报名域后端）、`c9e8f46`（三个报名页面 + 镜像构建）、`6ead33c`（`registration`/`status_log` 建表与演示数据）、`8bd34b0`（K8s MySQL/Backend/Frontend Deployment 与 Service）、`9a0a795`（文档与接口用例）、`73358b0`（按评审意见对齐 `common` 契约）。
- 产出：`RegistrationController`、`RegistrationService`、`RegistrationStateMachine`、`RegistrationNoShowJob`、`frontend/Dockerfile`、`frontend/nginx.conf`、`11-backend-deploy`、`12-frontend-deploy`、`13-services`、`课程设计报告-MVVM.docx`。

---

## 3. lqk 负责章节

> 原 `docs/ai-usage-statement-lqk.md` 全文并入，内容未改动。

如实记录本模块在哪些环节使用了 AI 辅助、产出了什么、以及人工复核了哪些点。

### 3.1 使用的工具与环节

| 环节 | AI 辅助内容 | 人工复核 / 校验 |
|---|---|---|
| 数据库设计 | 协助生成 03 分片 DDL（`checkin_record`、`feedback`）字段、索引、唯一键与 CHECK 约束；整理种子数据骨架 | 对照 `database-design.md` 与实体类逐字段核对类型、可空、默认值；本机 MySQL 实测建表通过 |
| 后端骨架 | 生成签到 / 评价 / 统计三域的实体、Mapper、DTO、VO 与统计聚合 Mapper；按依赖倒置生成报名只读 / 推进端口接口与签到、评价写链路编排骨架 | 核对错误码段位（30xxx / 31xxx / 32xxx，不跨段）、跨模块边界（不注入别人 Mapper、不写别人表）；端口 Bean 缺失时可空兜底不抛 NPE；`mvnw clean compile` 通过 |
| 前端实现 | 生成 api 封装、签到 / 统计 / 个人中心 / 404 页面、`StatCard` / `EmptyState` 组件与路由模块、app store；补听讲标记入口、单场统计查询块与讲座详情评价面板 `FeedbackPanel` | 核对路由 meta 角色口径、三态占位、提交防重复；`npm run build` 通过 |
| 接口测试 | 生成三个 `.http` 测试集合（主流程 + 异常 + 越权），入参对齐 DTO | 用例错误码与 `ResultCode` 段位一一对应；只读三接口（签到 / 评价 / 统计）已本机直跑 code=0；写链路待报名域端口接通后补实测 |
| 文档与运维 | 协助整理数据库设计章节、运维手册框架、业务流 / 运行 / 贡献表素材与统计口径 | 文档口径与代码、DDL 三处对齐；待环境的证据位明确标注「待补」，不填实测值 |
| 环境排查 | 协助定位 Git 写对象被拦截、JDK / Maven / Node 环境变量、MySQL 客户端参数等问题 | 每条结论以本机命令实测输出为准，未凭推断下结论 |

### 3.2 人工把关的边界

- **不越界改共享文件**：`common/`、`request.js`、路由汇总、总装 `schema.sql`/`seed.sql` 等共享白名单归对应 owner，AI 只在 lqk 自己的域与分片内生成内容。
- **不伪造运行证据**：Compose 起服务、集群部署、HPA 压测、发布回滚等尚未在本机环境跑通的条目，文档中标注「待环境 / 待补」，不提前写实测输出或截图编号结果。
- **业务口径人工确认**：到场率分母、匿名评价处理、唯一键与逻辑删除策略、状态机跨模块调用方式，均由人工按分工文档确认后落地。

### 3.3 未使用 AI 的部分

- 仓库协作操作（分支、提交、推送、PR 流程）由本人按团队规范手动执行。
- 对他人模块（auth / lecture / registration）的代码与配置，仅做只读核对与契约确认，未由 AI 代为修改。

> 补充（2026-12-10，zjx）：lqk 原文档中「写链路待报名域端口接通后补实测」一条**现已达成**。
> 报名域端口在 `73358b0` 接通后，2026-12-10 在 K8s 部署态经 Ingress 实测：
> 学生提交 `POST /api/feedbacks` → 评价落库 → 报名单由 `ATTENDED` 推进到 `EVALUATED` →
> `status_log` 新增一行 `operator_type=USER`，三处同时变化，证明 lqk 的代码确实调用了
> lhg 的状态机而非自己改表。证据见 `evidence/08-e2e/01-business-chain.txt`。
