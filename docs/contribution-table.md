# 贡献表｜lhg 行（合并进 docs/contribution-table.md 时拷贝下面这张表）

| 成员 | 学号 | 负责业务域 | 后端模块 / 关键类 | 数据表 | 前端页面 / 组件 | 容器与 K8s 产出 | 文档 / 报告 | PR 数 | 有效提交数 |
|---|---|---|---|---|---|---|---|---|---|
| lhg | 2400770080 | 报名与名额限流（并发核心）+ 前端镜像与 K8s 编排 | `registration`：`RegistrationController`、`RegistrationService`、`RegistrationStateMachine`、`RegistrationMapper`、`StatusLogMapper`、`LectureQueryPort`（跨域端口）、`RegistrationNoShowJob` | `registration`、`status_log` | 页面 `MyRegistration` / `RegistrationDetail` / `WaitlistManage`；组件 `PaginationTable` / `FormDialog`；`api/registration.js`、`router/modules/registration.js` | `frontend/Dockerfile`（Node→Nginx 多阶段）、`.dockerignore`、`nginx.conf`（try_files + /api 反代）、`k8s/10-mysql-deploy`、`11-backend-deploy`、`12-frontend-deploy`、`13-services` | `incident-record.md`（主笔）、`business-flow-record.md` 第 2 节、`api-test/registration.http`、`课程设计报告-MVVM.docx`（主笔） | 0（待 PR 合并回填，目标 ≥3） | 13（`git shortlog -sn --all --no-merges` 口径） |
| lqk | se_24____（冻结前回填） | 签到核销 + 评价 + 统计（流程终点） | `checkin`：`CheckinRecord`、`CheckinRecordMapper`、`CheckinCreateDTO`/`BatchCheckinDTO`/`CheckinQueryDTO`、`CheckinRecordVO`/`BatchCheckinVO`/`BatchCheckinFailVO`、`CheckinRecordService`、`CheckinRecordController`、`AttendedController`、`port/RegistrationBrief`/`RegistrationReadPort`/`RegistrationTransitionPort`；`feedback`：`Feedback`、`FeedbackMapper`、`FeedbackCreateDTO`/`FeedbackQueryDTO`、`FeedbackVO`、`FeedbackService`、`FeedbackController`；`stats`：`StatsMapper`、`StatsRangeQueryDTO`、`StatsOverviewVO`/`LectureStatsVO`/`AttendanceRateVO`、`StatsService`、`StatsController` | `checkin_record`、`feedback` | 页面 `Checkin` / `Stats` / `Profile` / `NotFound`；组件 `StatCard` / `EmptyState` / `FeedbackPanel`；`api/checkin.js`、`api/feedback.js`、`api/stats.js`；`router/modules/checkin.js`、`feedback.js`、`stats.js`；`stores/app.js` | `compose.yaml`（三服务编排 + MySQL 具名卷与 initdb 挂载）、`k8s/20-ingress.yaml`、`k8s/21-backend-hpa.yaml` | `database-design.md`（主笔）、`runbook.md`（主笔）、`api-test/checkin.http`、`feedback.http`、`stats.http`、`课程设计报告-Docker.docx`（主笔） | 0（待 PR 合并回填，目标 ≥3） | 13（`git shortlog -sn --all --no-merges` 口径） |

## 提交数核算命令（填表前跑一遍，把输出粘在 PR 描述里）

```bash
# 本人在主干上的全部提交
git log --author="lhg的GitHub邮箱" --oneline | wc -l

# 按人汇总（老师核对贡献分时会用这条）
git shortlog -sn --all --no-merges

# 本人各提交的时间分布（证明不是最后三天集中刷）
git log --author="lhg的GitHub邮箱" --pretty=format:"%ad %s" --date=short | sort
```

## 答辩自述要点（每人 3 分钟，lhg 版）

1. **业务**：报名 → 名额满转候补 → 取消/未签到释放 → 队首自动转正，一条链路闭环。
2. **并发**（必被追问）：唯一键 + `SELECT ... FOR UPDATE` 的 next-key 锁 + 状态机条件更新，三道防线，现场给 SQL 解释"为什么不会超卖"。
3. **状态机**：8 个状态、合法流转表在 `RegistrationStateMachine.ALLOWED`，所有变更都写 `status_log`，异常流转抛 20001。
4. **容器**：前端两阶段构建（Node 构建 → Nginx 运行，镜像从 ~500MB 降到 ~50MB），`try_files` 解决刷新 404，`/api` 反代到 Service DNS。
5. **K8s**：MySQL 用 `Recreate` + PVC；后端 `startupProbe` 给 JVM 冷启动留窗口；前端探针只探 `/healthz` 不探 `/api/health`（避免后端故障连坐）。
6. **故障**：F2 —— Service selector 与 Pod label 不一致导致 Endpoints 为空，用 `get endpoints` 一条命令定位，最小修复是 patch selector 而不是重启 Pod。