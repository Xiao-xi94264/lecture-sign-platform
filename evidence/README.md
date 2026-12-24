# evidence/ 总索引

> 本目录是**验收证据**，不是文档。每份证据都能追溯到一条具体命令与一个具体时间点，
> 且都可以重跑（采集脚本一并入库）。
>
> 编排约定：`NN-<项>-<补>.txt`，`NN` 对应各子目录 README 里的采集项编号；
> 按人分工的目录用子目录区分（`lqk/`、`zjx/`）。
>
> **【口径说明 · 2026-12-24 补】** 早期采集用的是旧命名与旧集群，原始输出**一字不改**保留
> （改了就等于伪造证据），对照关系如下：
>
> | 证据里写的 | 现在的仓库/集群 |
> |---|---|
> | 镜像 `lsp-api:*` / `lsp-web:*` | `g12-api:*` / `g12-web:*` |
> | 命名空间 `lecture-sign-platform` | `enterprise-g12` |
> | 库名 `LectureSignPlatform` / `lecturesignplatform` | 部署用 `ctts_g12`（本地开发仍用 `lecturesignplatform`） |
> | 集群 Docker Desktop 内置 K8s（kind v1.36.1） | 2026-12-18 起为 minikube v1.34.0 / K8s v1.31.0 |
>
> 旧命名的完整采样在 `05-release-rollback/archive-old-naming/` 与 `07-incident/archive-old-naming/`，
> 属**有意归档**，不是漏改。

## 目录一览

| 目录 | 对应验收 | 状态 | 采集人 |
|---|---|---|---|
| `01-image/` | Docker 镜像构建与瘦身 | ✅ 双镜像清单 + 分层 | lqk、zjx |
| `02-compose/` | Compose 编排（C-1~C-5） | ✅ 5 项全采，含 132 万行持久化复验 | lqk、zjx |
| `03-k8s-deploy/` | K8s 部署（A3/A4/A6 + 12 类资源） | ✅ 真实集群实跑，18 份 | zjx |
| `04-logs-events/` | 日志与 Events | 🟡 健康检查与种子一致性已采 | lqk |
| `05-release-rollback/` | 发布 / 异常发布 / 回滚 | ✅ zjx 份完成；lqk 份清单就位 | zjx、lqk |
| `06-hpa/` | HPA 自动扩缩 | ✅ 实测 2→3→4→3→2 | zjx（owner lqk） |
| `07-incident/` | F2 故障演练 | ✅ 注入→503→诊断→修复→200，26 秒 | zjx |
| `08-e2e/` | 端到端跨域链路（部署态） | ✅ 经 Ingress 提交评价 → 触发报名域状态机 → `status_log` 留痕 | zjx |

另有三份单文件证据（早期，开发态）：
- `m2-e2e-checkin.md` + 两张截图：报名→签到→听讲→评价全链路（本地 `spring-boot:run`）
- `m2-frontend-backend-closeout.md`：M2 收尾时 21 项断言回归
- `api-stats-role-guard-lqk.txt`、`api-readonly-check-lqk.txt`：统计接口角色守卫实测

> `08-e2e/` 与 `m2-e2e-checkin.md` 是**同一条链路在两个环境下的交叉验证**（部署态 vs 开发态），
> 不是重复采集。两者的差异与互补关系写在 `08-e2e/01-business-chain.txt` 第零节。

## 三条硬证据（答辩最可能被抽的）

1. **12 类 K8s 资源全部真跑** → `03-k8s-deploy/10-resource-inventory.txt`
2. **三个 Service 的 Endpoints 非空** → `03-k8s-deploy/04-services-endpoints.txt`
3. **容器/Pod 重建后数据不丢** → `02-compose/06-volume-rebuild-full.txt`（132 万行）
   与 `03-k8s-deploy/19-sts-pod-recreate.txt`（StatefulSet 侧）

## 证据的诚实边界（写在最前面，避免被追问时被动）

| 现象 | 常见误解 | 实际情况 |
|---|---|---|
| 结论全是 `.txt` 没有 `.png` | "没截图就是没做" | K8s/Curl/MySQL 的验收点都是文本输出（Endpoints 非空、HPA TARGETS、行数对比），截图不增加信息量且不可 diff。需要图片的场合可现场重跑并截屏 |
| `lsp-api:v2` 与 `v1` 镜像 ID 相同 | "造假发版" | 发布演练只验证**流程**（新 RS、滚动、回滚）。真实 v2 应由 CI 构建，已在 `05-release-rollback/README.md` 写明 |
| 数据库实验在 9.7.1 上跑，交付写 8.0.40 | "版本不一致" | 容器内统一 `mysql:8.0.40`；宿主 9.7.1 只用于本机实验，`database/evidence/*.md` 已注明 |
| NetworkPolicy 早期文档说 kindnet 不支持 | "策略白写了" | 2026 年随 kind 1.36 发行的 kindnet **已支持**。本项目用三组对照实测证明策略在生效，并纠正了旧结论 |
| F2 工单写 502，实测 503 | "记录不实" | 分层差异：浏览器看到的（经前端 Nginx）是 502，直连 Ingress 是 503。已在 `docs/incident-record.md` 附录 C 说清 |

## 重跑方式

每个目录都有采集脚本（`02-compose/collect-compose.sh`、`03-k8s-deploy/collect-k8s.sh`、
`04-logs-events/collect-events.sh`、`05-release-rollback/lqk/rollback-demo.sh`、
`06-hpa/load-test.sh`）。脚本只做幂等 apply 与只读采集，不会破坏环境。
