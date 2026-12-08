# 运行记录｜lhg 负责章节（合并进 docs/operation-record.md 第 2 节）

> 格式：时间 / 操作人 / 环境 / 动作 / 命令或页面 / 结果 / 证据编号。
> 只记"我真的做过并留下证据"的动作，便于老师对照 `evidence/` 抽查。

| # | 时间 | 动作 | 命令 / 页面路径 | 结果 | 证据 |
|---|---|---|---|---|---|
| 1 | 2026-12-03 20:10 | 建表并灌入演示数据 | `mysql -h127.0.0.1 -ulsp -p LectureSignPlatform < schema.sql` | 2 张表 + 12 条报名单 + 15 条日志，`SELECT COUNT(*)` 核对通过 | `evidence/03-k8s-deploy/db-init.png` |
| 2 | 2026-12-04 10:20 | 本地启动后端自测报名接口 | `/doc.html` → POST 报名 | `code=0`，状态 REGISTERED | `evidence/flow/2-1-register.png` |
| 3 | 2026-12-04 10:35 | 并发压测名额 | 20 并发脚本 | REGISTERED=5，WAITLISTED=15，队号无重号 | `evidence/flow/2-3-concurrency.png` |
| 4 | 2026-12-04 21:00 | 构建前端镜像 | `docker build -t lsp-web:v1 ./frontend` | 成功，镜像 ~48MB（两阶段） | `evidence/01-image/lsp-web-build.png` |
| 5 | 2026-12-04 21:30 | compose 起三件套 | `docker compose up -d` → `docker compose ps` | 3 个服务 Up，前端 80 可访问 | `evidence/02-compose/`（lqk 汇总，本人截图在其中） |
| 6 | 2026-12-05 09:40 | 集群部署 | `kubectl apply -f k8s/` → `get pods,svc` | 3 Pod Running，3 Service 有 ClusterIP | `evidence/03-k8s-deploy/` |
| 7 | 2026-12-05 09:45 | 首次核对 Endpoints | `kubectl get endpoints -n lecture-sign-platform` | **backend/mysql 为 `<none>`** → 转入故障工单 | `evidence/07-incident/01-endpoints-empty.png` |
| 8 | 2026-12-05 09:52 | 修复 selector 并恢复 | `kubectl patch svc ...` | Endpoints 恢复，`/api/health` 显示 database UP | `evidence/07-incident/05-recovered.png` |
| 9 | 2026-12-05 10:30 | 发布回滚演练（本人独立完成一遍） | `set image` → v2 → `rollout status` → `undo` | 见下方命令序列 | `evidence/05-release-rollback/lhg/` |
| 10 | 2026-12-05 11:10 | 手写 F2 工单 | `docs/incident-record.md` | 七段式完成，附录由 zjx/lqk 提供 | 本文档 |

## 第 9 条的完整命令序列（人人必做，答辩会随机让人复述）

```bash
kubectl set image deploy/lecture-sign-platform-backend api=lsp-api:v2 -n lecture-sign-platform
kubectl rollout status deploy/lecture-sign-platform-backend -n lecture-sign-platform
kubectl rollout history deploy/lecture-sign-platform-backend -n lecture-sign-platform

# 异常发布：用不存在的标签，观察 ImagePullBackOff + Events + 探针不通过
kubectl set image deploy/lecture-sign-platform-backend api=lsp-api:v9 -n lecture-sign-platform
kubectl get pods -n lecture-sign-platform
kubectl describe pod -n lecture-sign-platform <新Pod名> | tail -20

# 回滚
kubectl rollout undo deploy/lecture-sign-platform-backend -n lecture-sign-platform
kubectl rollout status deploy/lecture-sign-platform-backend -n lecture-sign-platform

# 手动扩缩
kubectl scale deploy/lecture-sign-platform-backend --replicas=1 -n lecture-sign-platform
```

> 说明：`rollout undo` 能救回来的前提是**镜像标签带版本号**（v1/v2 而不是 latest），这也是禁止 latest 的实战理由。

## 3. lqk 负责章节（签到核销 / 评价 / 统计）

| # | 时间 | 动作 | 命令 / 路径 | 结果 | 证据 |
|---|---|---|---|---|---|
| 1 | 2026-12-06 | 03 分片 DDL 在本机 MySQL 建表实测 | `mysql ... LectureSignPlatform < database/modules/03_lqk_checkin_feedback.sql` | `checkin_record`、`feedback` 两张表建成，字段 / 唯一键 / 索引 / CHECK 约束与设计文档一致 | 待补 `evidence/04-logs-events/db-tables.png` |
| 2 | 2026-12-06 | 后端编译校验 | `backend/ ./mvnw.cmd -q clean compile -DskipTests` | EXIT=0，StatsMapper 及签到 / 评价 / 统计三域骨架编译通过（target/classes 99 个 .class） | 命令输出 `evidence/构建自检-lqk.txt`；终端截图待人工补 `evidence/04-logs-events/backend-compile.png` |
| 3 | 2026-12-06 | 前端构建校验 | `frontend/ npm run build` | EXIT=0，Vite 构建成功，Checkin / Stats / Profile 等页面产物生成（dist 40 个文件） | 命令输出 `evidence/构建自检-lqk.txt`；终端截图待人工补 `evidence/01-image/frontend-build.png` |
| 4 | 2026-12-07 | 总装 schema / seed 导入本机库核对 | `mysql ... LectureSignPlatform < database/schema.sql` → `seed.sql` | 七表行数 role3 / user10 / lecture10 / registration12 / status_log15 / checkin7 / feedback2，与种子一致 | 行数核对见 `evidence/04-logs-events/05-health-db-up.txt`；截图待补 `evidence/04-logs-events/db-seed.png` |
| 5 | 2026-12-07 | 签到 / 评价写链路骨架落地（依赖倒置端口） | 新增 `checkin/port` 只读 / 推进端口与 Brief、批量结果 VO；补签到 / 评价 Service 写方法、Controller 写映射与听讲标记 Controller；前端补听讲入口与单场统计查询 | `mvnw clean compile` EXIT=0、`npm run build` EXIT=0；端口适配 Bean 待报名域接通 | 编译 / 构建输出 `evidence/构建自检-lqk.txt` |
| 6 | 2026-12-08 | 本机直跑健康探活与只读接口实测；补统计接口后端角色二次校验 | 后端 `java -cp` 直起；`GET /api/health`；登录 stu2024001 后调 overview / attendance-rate / checkins / feedbacks；StatsService 三入口统一 `requireOrganizerOrAdmin()`，学生直调统计接口按 40004 拒绝 | code=0，database=UP；四只读接口均 code=0：总览 10 讲座 / 6 有效报名 / 7 签到 / 2 评价 / 到场率 116.67% / 均分 4.5。角色校验实测：学生 role1 访问 overview 返回 40004，教师 role2 / 管理员 role3 访问 code=0 未误伤 | `evidence/04-logs-events/05-health-db-up.txt`、`evidence/api-readonly-check-lqk.txt`、`evidence/api-stats-role-guard-lqk.txt` |
| 7 | 2026-12-08 | 需求文档权限口径对齐；登记签到码比对端口缺口；复核编译 / 构建 | 对照前端路由角色与后端角色二次校验，回写 `requirements.md` 签到页 / 签到记录 / 统计三接口权限；`registration-port-lqk.md` 补签到码 `signCode` 跨域依赖；`CheckinRecordService` 标注 30001 比对 TODO | `mvnw clean compile` EXIT=0、`npm run build` EXIT=0；未改业务表与接口签名 | `evidence/构建自检-lqk.txt`（复核输出） |
| 8 | 2026-12-06 | 提交并推送 lqk 分支 | `git push origin feat/lqk-checkin` | 骨架与文档分文件推送到远程功能分支，未直推 main | 提交数冻结前用 `git shortlog` 回填，见贡献表 |
| 9 | 待环境 | Compose 起三服务并核对健康状态 | `docker compose config` → `docker compose --profile full up -d --build` → `docker compose ps` | 待补：mysql / backend / frontend 均 running / healthy | `evidence/02-compose/` |
| 10 | 待环境 | MySQL 数据卷持久化验证（A2 硬验收点） | 停删 mysql 容器 → 重建 → 查表与种子仍在 | 待补：重建后数据不丢 | `evidence/02-compose/mysql-volume-rebuild.png` |
| 11 | 待环境 | 集群部署与 Endpoints 核对 | `kubectl apply -f k8s/` → `get pods,svc,endpoints` | 待补：Pod Running、Endpoints 非空 | `evidence/03-k8s-deploy/`（lhg 主笔，lqk 补 mysql / events 部分） |
| 12 | 待环境 | 发布 / 异常发布 / 回滚演练（个人独立一遍） | 见下方命令序列 | 待补：v1→v2、v9 异常、undo 恢复 | `evidence/05-release-rollback/lqk/` |
| 13 | 待环境 | HPA 观察与压测 | `get hpa` / `describe hpa` / `top pods` + 压测脚本 | 待补：2→4 副本前后对比 | `evidence/06-hpa/` |
| 14 | 待环境 | MySQL 日志与集群 Events 采集 | `kubectl logs` / `get events --sort-by=.lastTimestamp` | 待补：无反复 Warning / 失败调度 | `evidence/04-logs-events/` |
| 15 | 2026-12-08 | 第七轮只读复核；统计总览前端补日期范围透传 | 复核端口适配 / DDL / 部署清单 / Stats SQL 口径 / 鉴权异常链路 / 9 接口契约；`npm run build` | 前端构建 EXIT=0，总览卡片随日期范围过滤，与到场率口径一致；后端编译复核 EXIT=0，本轮未改后端 Java | `evidence/构建自检-lqk.txt`（第七轮复核段） |
| 16 | 2026-12-08 | 第八轮复核；评价面板去重复弹错；统计总览日期参数文档与测试用例补齐 | 通读后端三域 Service / 实体 / VO / DTO / 错误码、前端页面 / 组件 / 路由 / 拦截器、文档口径与版本锁定；`FeedbackPanel.vue` 提交 catch 去除拦截器已统一弹出的重复 `ElMessage.error`；业务流文档与 `stats.http` 补总览 `startDate/endDate` 参数标注；`npm run build` | 前端构建 EXIT=0（23.03s）；本轮未改后端 Java；密钥扫描无真实密码 / 令牌泄漏；lqk 自有页面 catch 均为空 catch，错误提示统一走拦截器 | `evidence/构建自检-lqk.txt`（第八轮复核段） |

### 第 12 条命令序列（人人必做，答辩会随机让人复述）

```bash
# 发布 v1 → v2
kubectl set image deploy/lecture-sign-platform-backend api=lsp-api:v2 -n lecture-sign-platform
kubectl rollout status deploy/lecture-sign-platform-backend -n lecture-sign-platform
kubectl rollout history deploy/lecture-sign-platform-backend -n lecture-sign-platform

# 异常发布：不存在的标签，观察 ImagePullBackOff + Events + 探针不通过
kubectl set image deploy/lecture-sign-platform-backend api=lsp-api:v9 -n lecture-sign-platform
kubectl get pods -n lecture-sign-platform
kubectl describe pod -n lecture-sign-platform <新Pod名> | tail -20

# 回滚到上一版
kubectl rollout undo deploy/lecture-sign-platform-backend -n lecture-sign-platform
kubectl rollout status deploy/lecture-sign-platform-backend -n lecture-sign-platform

# 手动扩缩容
kubectl scale deploy/lecture-sign-platform-backend --replicas=2 -n lecture-sign-platform
```

### 第 13 条 HPA 观察命令

```bash
kubectl -n lecture-sign-platform get hpa lecture-sign-platform-backend-hpa
kubectl -n lecture-sign-platform describe hpa lecture-sign-platform-backend-hpa
kubectl -n lecture-sign-platform top pods
# 压测脚本与 2→4 副本前后截图存 evidence/06-hpa/
```
