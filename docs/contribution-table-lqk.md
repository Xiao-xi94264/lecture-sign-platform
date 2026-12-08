# 贡献表｜lqk 行（合并进 docs/contribution-table.md 时拷贝下面这张表）

| 成员 | 学号 | 负责业务域 | 后端模块 / 关键类 | 数据表 | 前端页面 / 组件 | 容器与 K8s 产出 | 文档 / 报告 | PR 数 | 有效提交数 |
|---|---|---|---|---|---|---|---|---|---|
| lqk | se_24____（冻结前回填） | 签到核销 + 评价 + 统计（流程终点） | `checkin`：`CheckinRecord`、`CheckinRecordMapper`、`CheckinCreateDTO`/`BatchCheckinDTO`/`CheckinQueryDTO`、`CheckinRecordVO`/`BatchCheckinVO`/`BatchCheckinFailVO`、`CheckinRecordService`、`CheckinRecordController`、`AttendedController`、`port/RegistrationBrief`/`RegistrationReadPort`/`RegistrationTransitionPort`；`feedback`：`Feedback`、`FeedbackMapper`、`FeedbackCreateDTO`/`FeedbackQueryDTO`、`FeedbackVO`、`FeedbackService`、`FeedbackController`；`stats`：`StatsMapper`、`StatsRangeQueryDTO`、`StatsOverviewVO`/`LectureStatsVO`/`AttendanceRateVO`、`StatsService`、`StatsController` | `checkin_record`、`feedback` | 页面 `Checkin` / `Stats` / `Profile` / `NotFound`；组件 `StatCard` / `EmptyState` / `FeedbackPanel`；`api/checkin.js`、`api/feedback.js`、`api/stats.js`；`router/modules/checkin.js`、`feedback.js`、`stats.js`；`stores/app.js` | `compose.yaml`（三服务编排 + MySQL 具名卷与 initdb 挂载）、`k8s/20-ingress.yaml`、`k8s/21-backend-hpa.yaml` | `database-design.md`（主笔）、`runbook.md`（主笔）、`api-test/checkin.http`、`feedback.http`、`stats.http`、`课程设计报告-Docker.docx`（主笔） | 0（待 PR 合并回填，目标 ≥3） | 24（`git shortlog -sn --all --no-merges` 口径，2026-12-08 回填） |

## 提交数核算命令（填表前跑一遍，把输出粘在 PR 描述里）

```bash
# 本人在分支上的全部提交
git log --author="3295657165@qq.com" --oneline | wc -l

# 按人汇总（老师核对贡献分时会用这条）
git shortlog -sn --all --no-merges

# 本人各提交的时间分布（证明不是最后三天集中刷）
git log --author="3295657165@qq.com" --pretty=format:"%ad %s" --date=short | sort
```

## 答辩自述要点（每人 3 分钟，lqk 版）

1. **业务链路**：签到核销（学生自助签到码 / 主讲人批量）→ 标记听讲 → 提交评价 → 到场率与均分统计，是主流程的终点闭环。
2. **统计口径**（必被追问）：到场率 = 签到人数 / 有效报名人数，有效报名剔除候补、已取消；分母为 0 时兜底返回 0，不返回 null；均分保留一位小数，到场率两位小数。聚合 SQL 在 `StatsMapper`，只读 registration / checkin_record / feedback 三张表。
3. **跨模块边界**：只调用报名域 / 讲座域的 Service，不注入别人的 Mapper、不写别人的表；报名单状态推进一律走报名域状态机并写 `status_log`，lqk 不直接 `update registration set status`。
4. **数据设计**：签到与评价都用唯一键 `(registration_id, deleted)` 兼容逻辑删除，保证一条报名记录最多一条签到、一条评价；评分 `score` 用数据库 CHECK 约束限定 1~5，Service 层再校验一次。
5. **容器与 K8s**：Compose 用具名卷 `mysql-data` 持久化 MySQL，`/docker-entrypoint-initdb.d` 自动导入 schema/seed；Ingress 把 `/api` 转发后端、`/` 转发前端；HPA 在 2~4 副本间按 CPU 60% 伸缩，前提是 metrics-server 就绪且后端容器声明了 `requests.cpu`。
6. **前端三态**：列表 / 图表统一覆盖加载中、空数据、错误三态（`EmptyState`），提交按钮防重复点击；匿名评价由后端置空评价人，不在前端做唯一匿名判断。
