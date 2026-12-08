# 环境前置状态与阻塞清单（lqk 份）

> 采集时间：2026-12-08（本机 Windows，标准会话只读探测）
> 原则：证据必须来自本机真实命令输出；尚未跑通的条目一律标注「待环境」，不伪造截图、日志或副本数。

## 1. 已就绪（本机实测）

| 项 | 实测结果 | 采集命令 |
|---|---|---|
| JDK | openjdk 17.0.21.1（基线 17.0.x，主版本 17 达标） | `java -version` |
| Node / npm | v22.23.2 / npm 10.9.8（基线 22.22.2 / 10.9.7，主版本达标） | `node -v` / `npm -v` |
| 后端编译 | `mvnw clean compile -DskipTests` 退出码 0，产出 99 个 `.class` | `backend/mvnw.cmd -q clean compile -DskipTests` |
| 前端构建 | `npm run build` 退出码 0，`dist` 40 个产物、约 2521.6 KB | `frontend/npm run build` |
| MySQL 服务端 | MySQL 8.0.27 已安装；注册服务 MySQL80 处于 Stopped，标准会话无权 `Start-Service`，本次经 `mysqld --defaults-file=...my.ini` 直起，3306 监听中，root / lsp 账号均可连通 | `Get-NetTCPConnection -LocalPort 3306`；mysql 客户端 `SELECT CURRENT_USER()` |
| MySQL 库表文件 | 数据目录 `D:\mysql-8.0.27-winx64\data\lecturesignplatform\` 下已见 7 张表 ibd：`sys_role / sys_user / lecture / registration / status_log / checkin_record / feedback`；表行数与内容需起库后连客户端复核 | 数据目录只读列举 |

> 编译 / 构建通过只证明源码可独立构建，**不替代**容器镜像构建（01-image）、Compose 编排（02-compose）与集群部署（03/05/06）证据。

## 2. 缺失工具（evidence 采集的硬阻塞）

本机从未安装，注册表、winget 已装清单、常见安装目录均为空：

| 工具 | 基线版本（env-baseline 1.3） | 本机状态 | winget 检索可装版本 | 阻塞的证据编号 |
|---|---|---|---|---|
| Docker Desktop（Engine 26.x） | 4.34+，compose v2.29 | 未安装 | 4.102.0（`Docker.DockerDesktop`） | 02-compose C-1~C-5；01 镜像构建；03 集群节点 |
| kubectl | v1.30.2 | 未安装 | 1.37.3（`Kubernetes.kubectl`） | 03 部署；05 R-1~R-7；06 H-1~H-7 |
| minikube | v1.34.0 | 未安装 | 1.39.0（`Kubernetes.minikube`） | 03 集群；05 发布回滚；06 HPA |
| metrics-server | v0.7.1（minikube addon） | 未安装 | 随 minikube addon 安装 | 06 H-1~H-7（缺它指标恒为 `<unknown>`） |

## 3. 其它阻塞（非 lqk 边界内可解）

- **后端 Dockerfile 缺失**：按分工 `backend/Dockerfile` 归 zjx（Maven → JRE 多阶段）。当前 `backend/` 下无 Dockerfile，`docker build -t lsp-api:v1 ./backend` 会失败；在 zjx 落地前，后端镜像与 backend 容器证据无法采集。
- **本机 MySQL 未运行**：`/api/health` 返回 `database: UP` 的本机直跑证据，需先在管理员终端启动 MySQL80 并确认 `lsp` 账号与 `LectureSignPlatform` 库就绪。

## 4. 受影响证据条目对照

| evidence 目录 | 负责人 | 条目 | 当前状态 |
|---|---|---|---|
| `02-compose/` | lqk | C-1 配置校验 / C-2 起服务 / C-3 状态 / C-4 日志 / C-5 卷重建持久化 | 待 Docker 环境 |
| `04-logs-events/` | lqk（mysql + events） | E-1 MySQL Pod / E-2 MySQL 日志 / E-3 describe / E-4 集群 Events；E-5 后端连库 UP | E-1~E-4 待集群；**E-5 已本机直跑采集**，见 `05-health-db-up.txt`；只读链路核对见 `../api-readonly-check-lqk.txt`；统计接口后端角色二次校验实测见 `../api-stats-role-guard-lqk.txt` |
| `05-release-rollback/lqk/` | lqk | R-1~R-7 基线 / v1→v2 / rollout / 历史 / v9 异常 / undo / 扩缩 | 待 minikube + kubectl |
| `06-hpa/` | lqk | H-1~H-7 基线 / describe / top / 压测前后副本 / 回落 | 待 minikube + metrics-server |

## 5. 环境就位后的采集顺序

1. 安装 Docker Desktop，重启并启动 Docker daemon（安装步骤见仓库外脚本 `_evidence-collect.ps1`）。
2. `minikube start --cpus=2 --memory=4096` → `minikube addons enable metrics-server`，`kubectl top pods` 能出指标。
3. 先采 02-compose（`compose config` → `up -d` → `ps` → `logs` → 删 MySQL 容器重建验证数据仍在）。
4. 再采 03 部署（`kubectl apply -f k8s/` → `get pods,svc,pvc` → `get endpoints`）。
5. 按 `05-release-rollback/lqk/README.md` 跑发布 → 异常发布 → 回滚 → 扩缩。
6. 按 `06-hpa/README.md` 采 HPA 基线 / describe / top，压测观察 2→4 副本与回落。

> 命令序列与期望判据分别见各目录 README；本文件只记录前置状态与阻塞，不重复抄命令。
