# evidence/06-hpa（owner: lqk，实测采集：zjx 2026-12-10）

> **2026-12-18 更新（本轮交付版本）**：`01-hpa-lifecycle.txt` 是 minikube 上真实压测记录——
> 24 路并发打 `/api/health` → 利用率升到 100%/60% → 副本 2→3（desired 一路上到 4）→ 负载撤掉后回缩；
> 文件内含 `get hpa`、`top pods`、`describe hpa` 与 SuccessfulRescale 事件。
> 本机 minikube 集群无法访问外网 registry（busybox 之类压测镜像拉不下来），因此压测用"节点内 curl 并发"实现，
> 该边界在 `docs/operation-record.md` 的 HPA 小节里如实记录。

> HPA 自动扩缩证据。本轮已**在真实集群跑通**，不再有占位项。
> 环境：minikube v1.34.0 / Kubernetes v1.31.0（`01-hpa-lifecycle.txt` 为 2026-12-18 采集；kind 时代的旧输出见 `../README.md` 口径说明）
> 集群级前置：metrics-server（见 `../03-k8s-deploy/18-cluster-addons.txt`）

## 实测结果一览

| 编号 | 采集项 | 位置 | 实测结论 |
|---|---|---|---|
| H-1 | HPA 基线 | `01-hpa-lifecycle.txt`「一、扩容段」 | 基线 `cpu 1%/60%`，副本 2（= minReplicas） |
| H-2 | HPA 详情 | 同上「四、HPA 事件链」 | 目标 CPU 60%，缩放窗口与速率策略可见 |
| H-3 | 资源指标 | 同上「二、扩容后实测」 | `kubectl top pods` 四个 Pod 均有 CPU/内存读数 |
| H-4 | 压测前副本 | 同上 | 2 副本，单 Pod CPU 5~7m |
| H-5 | 压测 | 同上（BCrypt 登录请求，8 并发循环） | CPU 越过阈值：126% → 280% → 318%（分母 60%） |
| H-6 | 扩容后副本 | 同上 | **2 → 3 → 4**，4 副本时 CPU 213%/60% |
| H-7 | 撤压回落 | 同上「三、缩容段」 | **4 → 3 → 2**，受 300s 稳定窗口约束 |
| 附加 | 封顶验证 | 同上 | `ScalingLimited: TooManyReplicas`，被 maxReplicas=4 挡住 |

## 关键数字（复现时对照用）

| 参数 | 值 |
|---|---|
| `minReplicas` / `maxReplicas` | 2 / 4 |
| 目标 CPU 利用率 | 60% |
| backend `requests.cpu` | 250m |
| 单 Pod 触发阈值 | 250m × 60% = **150m** |
| 期望副本算法 | `ceil(当前副本 × 实测% / 60%)`，再被 maxReplicas 截断 |
| 缩容稳定窗口 | 默认 300 秒（`behavior.scaleDown.stabilizationWindowSeconds`） |
| 实测扩容耗时 | 约 2 分钟（2→4，含速率限制造成的逐级扩） |
| 实测缩容耗时 | 约 5 分钟（4→2，稳定窗口 + 两次间隔） |

## 为什么用登录请求当负载

`/api/auth/login` 每次都做一次 **BCrypt 哈希**（cost=10），单次约百毫秒纯 CPU 运算，
是最"干净"的 CPU 源：

- 不依赖数据库里的数据量——本集群只有 seed 的 10 条讲座，
  聚合类接口打不出负载；
- 不受网络带宽影响——请求体只有几十字节；
- 有真实业务含义，不是伪造的忙等循环。

代价是压测期间往 `login_log` 写入大量记录。本集群的触发器
`trg_login_log_no_update` / `trg_login_log_no_delete` 只拦 UPDATE/DELETE，
不影响 INSERT，所以不影响收敛。

## 前置条件（缺一会导致指标 `<unknown>`）

1. **metrics-server 必须就绪**，kind 环境要加 `--kubelet-insecure-tls`；
   否则 `kubectl get hpa` 的 TARGETS 恒为 `<unknown>`，事件报
   `unable to fetch metrics from resource metrics API`。
2. **被 HPA 管辖的每个 Pod 都必须声明 `requests.cpu`**——利用率的分母就是它。
   本次踩过一次：临时测试 Pod 带了 backend 标签却没写 requests，
   整个 HPA 立刻报 `missing request for cpu in container ...`，TARGETS 变 `<unknown>`。
3. **Deployment 清单里不要写死 `replicas`**，否则与 HPA 抢同一个字段，
   表现为 `get deploy` 长期停在 `1/2`。已从 `k8s/11-backend-deploy.yaml` 移除。

## 压测命令（本次实际用的）

仓库里的 `load-test.sh` 对 `/api/health` 施压（并发 50 / 总请求 2000），
能验证"链路扛不扛得住"，但**打不出 CPU 负载**——`/api/health` 只做一次连接检查，
耗时亚毫秒级。HPA 实测改用登录请求：

```bash
kubectl -n ingress-nginx run hpa-load --image=lsp-web:v1 --restart=Never --command -- \
  sh -c 'for i in 1 2 3 4 5 6 7 8; do
           ( while true; do
               wget -q -O /dev/null --header="Content-Type: application/json" \
                 --post-data="{\"username\":\"admin\",\"password\":\"LSP@2026\"}" \
                 http://lecture-sign-platform-backend.lecture-sign-platform:8080/api/auth/login
             done ) &
         done; wait'
```

放在 `ingress-nginx` 命名空间的三个理由：
1. 该命名空间在 `allow-backend-from-frontend` 的白名单里，能访问后端；
2. 带 frontend 标签会被前端 Service 的 selector 选进 Endpoints，
   Ingress 会把流量发给这个不提供 80 服务的 Pod，反而制造故障；
3. 不污染业务命名空间的资源清单。

停止负载：`kubectl -n ingress-nginx delete pod hpa-load`

## 判据

- 扩容触发：CPU 利用率持续高于 60%；受默认扩容速率约束（每 60s 最多翻倍或 +4 个），
  所以表现为 2→3→4 逐级扩，**不是一步到位**。
- 缩容谨慎：连续 5 分钟低于阈值才缩，避免指标抖动导致副本横跳。
- TARGETS 恒为 `<unknown>` 时：先查 metrics-server，再查容器有没有 `requests.cpu`。
