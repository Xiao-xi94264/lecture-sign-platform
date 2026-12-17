# evidence/04-logs-events（日志 + Pod 状态 + Events）

> **2026-12-18 更新（本轮交付版本）**：01~08 由 `collect-events.sh` 在 minikube 上真实采集，
> 每份文件头部都有「来源命令 / 采集时间 / 执行者 / context」，末尾有人工补充的「观察结论」；
> `--previous` 无历史日志的原因写在 08 号文件与本 README 第二节。
> 09、10 两份是 2026-12-08/09 的历史证据（旧命名时期），已改名保留并在文件末尾注明，不作为本轮证据。

> **每份证据必须写清三要素：来源命令、采集时间、观察结论。** 本节所有命令都在
> Namespace `enterprise-g12` 下执行，服务名 `g12-backend` / `g12-frontend` / `g12-mysql`。

## 一、采集范围（对应 4.4 要求）

| 编号 | 采集项 | 命令 | 期望观察 | 文件 |
|---|---|---|---|---|
| E-1 | 三个服务 Pod 状态 | `kubectl -n enterprise-g12 get pods -o wide` | 全部 Running，RESTARTS 为 0 | `01-pods.txt` |
| E-2 | 后端日志 | `kubectl -n enterprise-g12 logs deploy/g12-backend --tail=200 --timestamps` | 启动完成、`/api/health` 有请求日志、无异常堆栈 | `02-logs-backend.txt` |
| E-3 | 前端日志 | `kubectl -n enterprise-g12 logs deploy/g12-frontend --tail=100 --timestamps` | nginx 正常接请求，无 upstream 报错 | `03-logs-frontend.txt` |
| E-4 | MySQL 日志 | `kubectl -n enterprise-g12 logs deploy/g12-mysql --tail=200 --timestamps` | 初始化完成、无反复 crash、无 Permission denied | `04-logs-mysql.txt` |
| E-5 | describe pod | `kubectl -n enterprise-g12 describe pod -l app.kubernetes.io/name=g12-backend` | 探针正常、无 FailedMount / OOMKilled | `05-describe-backend.txt` |
| E-6 | Events 按时间排序 | `kubectl -n enterprise-g12 get events --sort-by=.lastTimestamp` | 无反复 Warning、无失败调度 / 拉取镜像 | `06-events.txt` |
| E-7 | 工作负载与服务快照 | `kubectl -n enterprise-g12 get deployment,service,endpoints,pvc` | Endpoints 非空、PVC Bound | `07-inventory.txt` |

采集脚本：同目录 `collect-events.sh`，一次性把 E-1~E-7 落到文件。
**脚本只做采集，不做删改**，输出原样保留，不改写、不美化。

## 二、关于 `--previous`（如实说明，非缺失）

`kubectl logs --previous` 只能取到**同一个 Pod 里上一个已退出的容器实例**的日志。
本项目的三个服务都是**单容器、无重启历史**的 Pod：

- `mysql` / `backend` / `frontend` 各自只有一个容器，Pod 从创建起 `RESTARTS = 0`；
- 没有出现过容器崩溃重启，因此不存在"上一个容器实例"，命令的真实返回是：

```text
$ kubectl -n enterprise-g12 logs deploy/g12-backend --previous --tail=50
error: previous terminated container "api" in pod "g12-backend-xxxxxxxxxx-xxxxx" not found
```

**这不是漏采集，而是"没有历史日志可采"**。真正需要 `--previous` 的场景（发布失败、
探针不过、容器反复重启）在本项目的 4.4 异常发布与 4.6 故障演练里有等效证据：

| 场景 | 等效证据位置 | 看什么 |
|---|---|---|
| 异常发布（新镜像起不来） | `../05-release-rollback/` | `rollout status` 卡住 + `describe pod` 的 Events + 新 Pod 的 `logs` |
| F2 服务路由故障（Endpoints 为空） | `../07-incident/` | 业务侧 502 + `get endpoints` 为空 + Service selector 对比 |
| 容器崩溃类问题 | 同上 | `describe pod` 里的 `Last State: Terminated, Reason: Error`，这条本身就记录了上一次退出 |

> 结论口径：**"本项目 Pod 无重启历史，`--previous` 返回 previous container not found；
> 崩溃类排查路径见 05/07 证据"**，答辩按这个说法讲，不虚构日志。

## 三、脱敏要求

- 日志与 Events 中不得出现真实密码、JWT、Token。采集后按下表逐项检查再入库：

| 敏感项 | 检查命令 | 处理 |
|---|---|---|
| 数据库密码 | `findstr /i "password" 02-logs-backend.txt` | 只允许出现 `password=****` 或 `change_me` 占位 |
| JWT / Token | `findstr /i "eyJ" *.txt` | 命中即整段删除并在文件头说明"已脱敏" |
| Secret 明文 | `findstr /i "JWT_SECRET" *.txt` | 只允许出现变量名，不允许出现值 |

## 四、判据

- Events 里出现 `BackOff` / `Unhealthy` / `FailedScheduling` / `ImagePullBackOff` 时，必须在
  `docs/operation-record.md` 或 `docs/incident-record.md` 记录根因与处置，不能只贴输出。
- MySQL 卷挂载异常会出现在 `describe pod` 的 `Volumes` 与 `Events` 的 `FailedMount` 中，
  需与 `kubectl get pvc` 的 `Bound` 状态对照。