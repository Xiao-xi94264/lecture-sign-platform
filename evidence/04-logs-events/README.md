# evidence/04-logs-events（lqk 份：MySQL 日志 + 集群 Events）

> 每条证据写清：**来源命令、采集时间、观察结论**。backend 日志归 zjx、frontend 日志归 lhg，本目录 lqk 只负责 MySQL 侧日志与集群 Events。
> 当前本机未安装 kubectl / minikube（见 `../00-环境前置状态-lqk.md`），E-1~E-4 为采集清单占位；E-5 后端连库 UP 已本机直跑采集（见 `05-health-db-up.txt`），集群 Pod 探针截图待环境就位后补。

## 待采集清单

| 编号 | 采集项 | 命令 | 期望观察 | 截图 / 文件 |
|---|---|---|---|---|
| E-1 | MySQL Pod 状态与重启次数 | `kubectl -n lecture-sign-platform get pods -l app.kubernetes.io/name=lecture-sign-platform-mysql -o wide` | Running，RESTARTS 为 0 | `01-mysql-pod.png`（待补） |
| E-2 | MySQL 日志 | `kubectl -n lecture-sign-platform logs deploy/lecture-sign-platform-mysql --tail=100` | 初始化完成、无反复 crash / 权限报错 | `02-mysql-logs.txt`（待补） |
| E-3 | Pod 事件 | `kubectl -n lecture-sign-platform describe pod <mysql-pod>` | 无 Unhealthy / FailedMount / OOMKilled | `03-mysql-describe.png`（待补） |
| E-4 | 集群 Events 排序 | `kubectl -n lecture-sign-platform get events --sort-by=.lastTimestamp` | 无反复 Warning、无失败调度 / 拉取镜像 | `04-events.png`（待补） |
| E-5 | 后端连库核对 | 后端 `/api/health` 返回 `database: UP` | 后端到 MySQL 链路通 | `05-health-db-up.txt`（已采集，本机直跑；集群 Pod 探针截图待环境） |

> 本机 2026-12-08 复采：`/api/health` 返回 `code=0`、`data.database=UP`，输出见 `05-health-db-up.txt`；lqk 只读统计/签到/评价接口本机核对见 `../api-readonly-check-lqk.txt`。
> 集群环境下的 Pod / 日志 / Events 截图仍待 minikube 就位后补采。

## 判据说明

- Events 里若出现 `BackOff` / `Unhealthy` / `FailedScheduling` / `ImagePullBackOff`，需在运行记录里记录根因与处置。
- MySQL 数据卷挂载异常会在 describe 的 Volumes 段体现，需对照 PVC 绑定状态。

## 采集脚本

同目录 `collect-events.sh` 已落盘（bash 语法已校验）：依次采集 E-1 Pod 状态、E-2 MySQL 日志、E-3 describe、E-4 集群 Events，输出落 01~04 文本。前置：项目已部署到集群、MySQL Deployment 与 PVC 就绪。
