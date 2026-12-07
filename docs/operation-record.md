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