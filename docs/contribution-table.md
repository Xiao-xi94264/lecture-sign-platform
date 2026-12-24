# 贡献表｜T29 讲座签到与反馈平台

> 本表是课程评分的**个人贡献核算依据**，数字全部来自仓库实测，不采用自报值。
> 复核方式见第 3 节：任何人跑一遍同样的命令，应得到同样的结果。

## 0. 统计口径（先说清算法，再看数字）

| 项 | 说明 |
|---|---|
| 统计时间 | 2026-12-24，tag **`v1.2-final`**（最终冻结版）。上一版为 2026-12-18 冻结 `v1.0-final` 时的数字，保留在下方口径变更说明里对照 |
| 统计仓库 | `https://github.com/Xiao-xi94264/lecture-sign-platform`，`main` 及全部本地/远程分支 |
| 统计命令 | `git shortlog -sn --all --no-merges`（**已加 `.mailmap` 归并同一人的多个身份**） |
| 「有效提交数」定义 | **非 merge 提交的条数**。merge 提交（`--no-ff` 合并分支时产生）不计入个人贡献，因为它不携带独立工作量 |
| 身份映射 | `zzjjxx <2172025182@qq.com>` = zjx（组长）；`LQK321 <3295657165@qq.com>` = lqk；`不路blue` / `blue` / `lhg` / `Xiao-xi94264` / `Bule-boy821`（lhg 本地、网页端与 IDE 登录产生的不同作者名/邮箱）全部归并为 **兰华贵** |

**2026-12-24 冻结实测输出（`v1.2-final`，原样粘贴，归并后）：**

```
    58  zzjjxx
    34  LQK321
    32  兰华贵
```

非 merge 提交合计 **124** 条；另有 merge 提交 11 条，`--all` 下提交总数 135 条。本表随 `v1.2-final` 冻结，**此后不再更新**；答辩现场若老师自己跑复核命令，条数只会 ≥ 本表（冻结后新增的提交不改变个人贡献比例）。

> 关于 `Bule-boy821`：这是 lhg 在 GitHub 网页端提交时由系统生成的 `users.noreply.github.com` 邮箱（首字母还写错过成 Bule）。已确认是本人在仓库所有者账号下操作，`.mailmap` 中加了映射，因此 shortlog 里不再出现独立身份。**归并只改统计口径，不改写任何历史提交**。
>
> 统计口径变更说明：2026-12-10 版只统计 `不路blue <2391459707@qq.com>` 一个身份（当时 6 条）；2026-12-18 加 `.mailmap` 归并后为 15 条；此后 lhg 又完成视觉改版、四服务编排、三份报告与 PPT 收尾、F2 故障演练、07-incident 文档修正、贡献表重算与两段演示视频入库，并把 `Bule-boy821` 一并归并；2026-12-24 冻结 `v1.2-final` 时为 32 条。数字变化来自真实提交，不来自口径放水。

## 1. 总表

| 成员 | 学号 | 负责业务域 | 数据表 | PR 数 | 有效提交数 |
|---|---|---|---|---|---|
| **zjx**（组长） | 2400770068 | 用户与会话（auth）＋ 讲座与分类（lecture）＋ 全部基础设施（Docker / K8s / CI）＋ 文档总装与验收 | 9 张（`sys_role`、`sys_user`、`lecture_category`、`lecture`、`lecture_material`、`login_log`、`operation_log`、`notification`、`password_reset_request`） | 0（见 3.2） | **58** |
| **lhg** | 2400770080 | 报名与名额限流（并发核心）＋ 场地/座位/路线域 ＋ 前端镜像与 K8s 编排 | 5 张（`registration`、`status_log`、`venue`、`venue_seat`、`venue_route`） | 0 | **32** |
| **lqk** | 2400770056 | 签到核销 ＋ 评价 ＋ 统计（流程终点） | 2 张（`checkin_record`、`feedback`） | 0 | **34** |

合计 16 张表、68 个接口、124 条非 merge 提交（三人身份均已由 `.mailmap` 归并，无待确认归属）。

> 口径说明：16 张表含 2026-12-10 之后的 `venue` / `venue_seat` / `venue_route`（场地区域，lhg）与 `password_reset_request`（忘记密码，zjx）；
> 68 个接口的统计口径是 `backend/src/main/java` 下全部 `@(Get|Post|Put|Patch|Delete)Mapping`（16 个 Controller 实测计数，2026-12-24 复核），含场地 12、座位 4、按人检索 3、可视化统计 4、忘记密码 5、我的评价 1 等后续新增。

## 2. 分项明细

### 2.1 zjx

| 维度 | 内容 |
|---|---|
| 后端类（`auth` 包） | `AuthController`、`UserController`、`AuthService`/`AuthServiceImpl`、`UserService`/`UserServiceImpl`、`entity/User`、`mapper/UserMapper`、`support/UserLookupAdapter`、DTO：`LoginDTO`/`RegisterDTO`/`PasswordDTO`/`ProfileUpdateDTO`/`UserQuery`/`UserStatusDTO`、VO：`LoginVO`/`UserVO` |
| 后端类（`lecture` 包） | `LectureController`、`CategoryController`、`LectureService`/`LectureServiceImpl`、`CategoryService`/`CategoryServiceImpl`、`entity/Lecture`、`entity/LectureCategory`、`mapper/LectureMapper`、`mapper/LectureCategoryMapper`、`port/UserLookupPort`、`support/LectureQueryAdapter`、`support/LectureStateMachine`、`support/SignCodeGenerator`、DTO ×6、VO ×2 |
| 后端类（`common` 包） | `Result`、`ResultCode`（全项目错误码段位表）、`BusinessException`、`GlobalExceptionHandler`、`JwtUtil`、`JwtInterceptor`、`UserContext`、`JacksonConfig`（雪花 ID 全局 `Long → String`）、`MybatisPlusConfig`、`Knife4jConfig`、`WebMvcConfig` |
| 前端页面 | `Home.vue`、`Login.vue`、`lecture/LectureList.vue`、`lecture/LectureForm.vue`、`lecture/LectureDetail.vue` |
| 前端组件 / 基建 | `SearchBar.vue`、`StatusTag.vue`、`api/request.js`（统一拦截器）、`api/auth.js`、`api/lecture.js`、`api/category.js`、`router/index.js` 及守卫、`main.js`、`vite.config.js`（开发代理 + 打包优化） |
| 容器 | `backend/Dockerfile`（Maven 构建阶段 → JRE 运行阶段，多阶段瘦身至 542MB）、`backend/.dockerignore`、`compose.yaml` 的 binlog/GTID 参数与触发器 initdb 挂载 |
| K8s | `00-namespace`、`01-configmap`、`03-mysql-pv`、`04-mysql-pvc`（独立 PVC）、`10-mysql-deploy`（Deployment + 1 副本 + RWO + Recreate，按课程验收方案）、`11-backend-deploy`（滚动策略 + 三探针）、`12-frontend-deploy`、`13-services`、`20-ingress`、`21-backend-hpa`、`22-networkpolicy`、`23-cronjob`、`24-backend-pdb`、`templates/02-secret.example`、`addons/metrics-server`、`addons/ingress-nginx` |
| 文档 | `requirements.md`、`database-design.md`（升级至 16 表）、`adr/0002-外键域内物理跨域逻辑.md`、`adr/0003-统计域只读聚合.md`、`evidence/` 全部采集脚本与 30+ 份实测记录、`incident-record.md`（附录 C1 现场记录、C2 历史记录）、`api-doc/` 重新生成、`answer-prep.md`（45 题）、`demo-script.md`（5 分钟）、`课程设计报告-JavaWeb.docx`、`课程设计报告/截图清单`（54 张）、`docs/team/` 四份协作文档 |

### 2.2 lhg

| 维度 | 内容 |
|---|---|
| 后端类（`registration`） | `RegistrationController`、`RegistrationService`、`RegistrationStateMachine`、`RegistrationMapper`、`StatusLogMapper`、`port/LectureQueryPort`、`RegistrationNoShowJob` |
| 后端类（`venue`，场地/座位/路线 19 个类） | `VenueController`、`SeatController`、`StatsVisualController`、`VenueService`、`SeatService`、`StatsVisualService`、`entity/Venue`、`entity/VenueSeat`、`entity/VenueRoute`、`mapper/VenueMapper`/`VenueSeatMapper`/`VenueRouteMapper`、`VenueSaveDTO`、`SeatClaimDTO`、VO×4、`StatsCacheWarmJob` |
| 前端 | `venue/VenueList.vue`（527 行）、`components/SeatMapBoard.vue`（座位图分区渲染与选座交互）、`ai/AskData.vue`、`registration/MyRegistration.vue`、`registration/RegistrationDetail.vue`、`registration/WaitlistManage.vue`、`components/PaginationTable.vue`、`FormDialog.vue`、`api/registration.js`；另负责全站视觉改版（登录页讲座背景、三端主题区分） |
| 容器 / K8s | `frontend/Dockerfile`（Node 构建 → Nginx 运行）、`frontend/.dockerignore`、`frontend/nginx.conf`、`11-backend-deploy`、`12-frontend-deploy`、`13-services`、`14-redis-deploy`（Redis Deployment + Service + 探针）、`22-networkpolicy` 中 redis 放行规则；`compose.yaml` 增补 redis 服务并把编排改为四服务 |
| 文档 | `incident-record.md` 主笔、`business-flow-record.md` 第 2 节、`api-test/registration.http`、`课程设计报告-MVVM.docx` |

### 2.3 lqk

| 维度 | 内容 |
|---|---|
| 后端类（`checkin`） | `CheckinRecord`、`CheckinRecordMapper`、`CheckinRecordService`、`CheckinRecordController`、`AttendedController`、DTO ×3、VO ×3、`port/RegistrationBrief`/`RegistrationReadPort`/`RegistrationTransitionPort` |
| 后端类（`feedback`） | `Feedback`、`FeedbackMapper`、`FeedbackService`、`FeedbackController`、DTO ×2、VO ×1 |
| 后端类（`stats`） | `StatsMapper`、`StatsService`、`StatsController`、`StatsRangeQueryDTO`、VO ×3 |
| 前端 | `checkin/Checkin.vue`、`stats/Stats.vue`、`profile/Profile.vue`、`components/StatCard.vue`、`EmptyState.vue`、`FeedbackPanel.vue`、`api/checkin.js`、`feedback.js`、`stats.js`、`stores/app.js` |
| 容器 / K8s | `compose.yaml` 初版（mysql/backend/frontend 三服务编排、具名卷、initdb 挂载；后续 redis 与四服务由 lhg 增补）、`20-ingress.yaml`、`21-backend-hpa.yaml` |
| 文档 | `database-design.md` 初版主笔、`runbook.md` 主笔、`api-test/` 三个 http 集合、`课程设计报告-Docker.docx`、`ai-usage-statement` 第 1~3 节草案 |

### 2.4 数据表归属与**实现程度**（必须如实标注）

16 张表中，有 4 张（`lecture_material` / `login_log` / `operation_log` / `notification`）**只有 DDL、种子数据与防篡改触发器，尚无业务代码接入**。本表如实列出，不把"建了表"说成"做完了功能"：

| 分片 | 表 | Owner | 代码接入 | 说明 |
|---|---|---|---|---|
| `01_zjx_user_lecture.sql` | `sys_role` | zjx | ✅ | 角色字典，`Role` 枚举 + 前端 `meta.roles` 双处对齐 |
| | `sys_user` | zjx | ✅ | 注册/登录/改密/资料/分页/启停 6 类接口 |
| | `lecture_category` | zjx | ✅ | 4 接口 + 列表筛选 + 表单下拉（P1 补齐） |
| | `lecture` | zjx | ✅ | CRUD + 发布/关闭/归档状态机 + 报名码生成 |
| `02_lhg_registration.sql` | `registration` | lhg | ✅ | 报名/候补/取消/转正全链路 |
| | `status_log` | lhg | ✅ | 每次流转留痕 |
| `03_lqk_checkin_feedback.sql` | `checkin_record` | lqk | ✅ | 自助签到码 + 批量核销 |
| | `feedback` | lqk | ✅ | 评价提交与查询 |
| `04_zjx_audit_notify.sql` | `lecture_material` | zjx | ⚠ **未接入** | 讲座资料表，DDL + 种子，无上传/列表接口 |
| | `login_log` | zjx | ⚠ **未接入** | 登录日志表，DDL + 种子，有 `no_update`/`no_delete` 两个触发器保证不可篡改，但登录流程未写入 |
| | `operation_log` | zjx | ⚠ **未接入** | 操作审计表，同上，有防篡改触发器，无写入点 |
| | `notification` | zjx | ⚠ **未接入** | 站内通知表，DDL + 种子，无接口、无触发源 |
| `05_venue_seat_route.sql` | `venue` | lhg | ✅ | 12 接口：CRUD + 三态状态（仅管理员可改）+ 按讲座绑定 |
| | `venue_seat` | lhg | ✅ | 选座图、行/列/区坐标；占用事实落 `registration.seat_no` 而非本表 |
| | `venue_route` | lhg | ✅ | 场地级路线 + 按座位运行时计算的入场/出场路线 |
| `09_password_reset.sql` | `password_reset_request` | zjx | ✅ | 5 接口：提交申请 / 查状态 / 列表 / 通过 / 驳回 |

**设计意图与现状的差距**（答辩要主动说，不要等人问）：这 4 张表是为"高级数据库"课程的审计与消息场景预留的，触发器（`trg_login_log_no_update` 等 4 个）已证明防篡改机制可行；但写入侧需要业务代码配套，当前未做。若老师追问，正确回答是"表与约束已就位、代码未接入"，而不是声称功能完整。

## 3. 提交数核算

### 3.1 命令

```bash
# 按人汇总（老师核对贡献分时用这条）
git shortlog -sn --all --no-merges

# 本人全部提交
git log --author="2172025182@qq.com" --oneline | wc -l

# 本人提交的时间分布（证明不是最后三天集中刷）
git log --author="2172025182@qq.com" --pretty=format:"%ad %s" --date=short | sort
```

### 3.2 关于 PR 数全为 0

三人均直接向 `main` 推送或本地 `--no-ff` 合并分支，**未走 GitHub PR 流程**。仓库虽有"必须走 PR"的保护规则，实际操作中被 bypass。

如实说明，不虚报。若老师要求 PR 数，可按分支补开：
`feat/zjx-user-lecture`、`feat/zjx-infra`、`feat/zjx-m2-closeout`、`feat/lhg-registration`、`feat/lqk-checkin` 五个分支都在远程，可逐一补 PR。

## 4. 答辩自述要点（每人 3 分钟）

### 4.1 zjx（组长）

1. **架构分层**：`auth` / `lecture` / `registration` / `checkin` / `feedback` / `stats` 六域，跨域只经 `port` 包接口（`UserLookupPort`、`LectureQueryPort`、`RegistrationReadPort`），不注入别人的 Mapper。理由见 `adr/0001`。
2. **外键策略**（必被追问）：域内建物理外键，跨域不建、只走逻辑关联。理由是"四份分片独立可执行"这一前提，详见 `adr/0002`。
3. **雪花 ID 与 JS 精度**：19 位 ID 超过 `Number.MAX_SAFE_INTEGER`（16 位），Jackson 全局配置 `Long → String` 序列化，否则前端所有 ID 末位被抹平——这是踩过的真 bug。
4. **基础设施**：`backend/Dockerfile` 多阶段把镜像压到 542MB；K8s 的 MySQL 按课程验收方案统一为 Deployment + 1 副本 + RWO PVC + `strategy: Recreate`（早期用过 StatefulSet，后按要求改回，理由见 10-mysql-deploy.yaml 头注释）；Frontend 用 Deployment +  PVC，因为后者在 Pod 重建时卷绑定不稳定。
5. **数据库五项技术**：索引优化、事务并发、约束、binlog 恢复、主从复制，每项都有实测证据在 `evidence/02-compose` 与 `database/evidence`，含**三个反直觉结论**（加索引可能更慢、延迟关联只有 3.2×、验证性能必须用有数据的区间）。

### 4.2 lhg

1. **业务**：报名 → 名额满转候补 → 取消/未签到释放 → 队首自动转正，一条链路闭环。
2. **并发**（必被追问）：唯一键 + `SELECT ... FOR UPDATE` 的 next-key 锁 + 状态机条件更新，三道防线。20 并发抢 5 名额的实测结果在 `database/evidence/02-transaction-concurrency-result.txt`：恰好 5 条 `REGISTERED` + 15 条 `WAITLISTED`。
3. **状态机**：8 个状态，合法流转表在 `RegistrationStateMachine.ALLOWED`，所有变更写 `status_log`，非法流转抛 20001。
4. **容器**：前端两阶段构建，`try_files` 解决刷新 404，`/api` 反代到 Service DNS。
5. **故障**：F2 —— Service selector 与 Pod label 不一致导致 Endpoints 为空。定位命令是 `kubectl get endpoints`，最小修复是 patch selector，**不要重启 Pod**（那会破坏"应用本来就没事"这个证据）。

### 4.3 lqk

1. **统计口径**（必被追问）：到场率 = 签到人数 / 有效报名人数，剔除候补与已取消；分母为 0 返回 0 而非 null；均分一位小数、到场率两位小数。
2. **跨模块边界**：只调报名域/讲座域的 Service，报名状态推进一律走报名域状态机，不直接 `update registration set status`。
3. **数据设计**：签到与评价都用 `(registration_id, deleted)` 唯一键兼容逻辑删除，保证一条报名最多一条签到、一条评价；`score` 有 CHECK 约束限定 1~5，Service 层二次校验。
4. **HPA**：2~4 副本按 CPU 60% 伸缩，前提是 metrics-server 就绪 + 容器声明 `requests.cpu`。缺任一条件 HPA 就永远 `<unknown>`。
5. **前端三态**：列表/图表统一覆盖加载中、空数据、错误三态，提交按钮防重复点击。

## 5. 待确认项

| 项 | 状态 |
|---|---|
| zjx 学号 | ✅ 已回填 `2400770068`（2026-12-10 由本人提供） |
| PR 数 | 当前 0，可按 3.2 补开 |
| 4 张未接入表 | 待决策：如实说明现状，或补写业务代码 |
