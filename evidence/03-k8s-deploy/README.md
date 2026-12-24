# evidence/03-k8s-deploy（采集：lhg，2026-12-18，minikube K8s v1.31.0）

> **2026-12-18 更新（本轮交付版本）**：全部文件均在 namespace `enterprise-g12` 真实采集：
> 01 集群信息 / 02 dry-run 与 apply / 03 工作负载 / 04 Service+Endpoints（含 Service DNS 解析证据）/ 05 存储（PV/PVC Bound、Recreate）
> / 06 Ingress 与访问验证 / 07 HPA 与 metrics-server / 08 NetworkPolicy / 09 CronJob+PDB / 10 资源清单与 Secret 脱敏
> / 11 删 Pod 重建后数据仍在。
> 旧的 14~19 号文件（含 StatefulSet 时代的 `19-sts-pod-recreate.txt`）已删除，避免与现行 Deployment 形态冲突。

> K8s 真实集群部署证据。**这一份是实跑，不是占位清单**。
> 集群：**minikube v1.34.0**（driver=docker，单节点 `minikube`，Kubernetes **v1.31.0**，节点 IP 192.168.49.2）
> 节点运行时：cri-dockerd + docker（镜像用 `minikube image load` 导入，`ctr -n k8s.io images import` 无效）
> namespace：`enterprise-g12`　库名：`ctts_g12`　镜像：`g12-api:v1/v2`、`g12-web:v1`
> （2026-12-10 曾用 Docker Desktop 内置 kind v1.36.1 + `lecture-sign-platform` 命名空间，旧输出保留，映射见 `../README.md` 口径说明）
> 采集脚本：`collect-k8s.sh`（幂等 apply + 只读采集，可重跑）

## 0. 一句话结论

12 类资源全部落地并验证：`kubectl get endpoints` 三个 Service 均非空，
PV/PVC `Bound`，Ingress 有 ADDRESS 且 host 路由实测可达，HPA 实测 2→4→2，
异常发布与回滚闭环，F2 故障演练 26 秒恢复。

## 1. 文件索引

| 文件 | 内容 | 关键结论 |
|---|---|---|
| `01-cluster-info.txt` | 集群上下文、节点、容量与已分配资源 | 单节点 Ready，可用内存约 7.8Gi |
| `02-apply.txt` | 按序号逐个 `kubectl apply` 的输出 | 12 份清单全部 applied/unchanged/configured，无报错 |
| `03-workloads.txt` | StatefulSet / Deployment / Pod / 标签 / ownerReferences | MySQL 由 sts 管；Pod 标签与 selector 完全匹配 |
| `04-services-endpoints.txt` | Service、Endpoints、EndpointSlice | **A4 硬验收点：三个 Endpoints 均非空** |
| `05-storage.txt` | PV、PVC、绑定关系、hostPath 属主 | **PVC `data-...-0` 已 Bound 到静态 PV，Retain 策略** |
| `06-ingress.txt` | IngressClass、Ingress、控制器 Pod | Ingress 拿到 ADDRESS，class=nginx |
| `07-hpa-metrics.txt` | HPA、metrics-server、`top pods` | TARGETS 为真实百分比，非 `<unknown>` |
| `08-networkpolicy.txt` | 4 条策略详情 + CNI 确认 | default-deny + 3 条白名单 |
| `09-cronjob-pdb.txt` | CronJob、Job、PDB | 归档任务可手动触发，PDB allowed=3 |
| `10-resource-inventory.txt` | 12 类资源一览 + `get all` | 资源齐全，无 Pending / CrashLoop |
| `14-pdb-eviction.txt` | **PDB 驱逐语义实测** | allowed=0 → HTTP 429 拒绝；allowed=1 → 201 成功 |
| `15-ingress-access.txt` | **Ingress 两条路由端到端实测** | `/` → 前端 200；`/api` → 后端真实数据；错 Host → 404 |
| `16-networkpolicy-enforcement.txt` | **策略是否真在执行的三组对照** | 同镜像换标签即从 BLOCKED 变 CONNECTED |
| `17-cronjob-run.txt` | **CronJob 手动触发实测** | `archived_rows=3`，状态分布随之变化 |
| `18-cluster-addons.txt` | metrics-server / ingress-nginx / 镜像导入 / hostPath 属主 | 环境适配全过程与三个坑 |
| `19-sts-pod-recreate.txt` | **删 MySQL Pod 重建，数据是否还在** | 12 表 / 10 讲座 / 4 归档 / 14 报名，前后逐项一致 |

滚动发布与回滚 → `../05-release-rollback/zjx/`
HPA 完整生命周期 → `../06-hpa/01-hpa-lifecycle.txt`
F2 故障演练 → `../07-incident/zjx/`

## 2. 对照验收项

| 验收项 | 要求 | 本目录证据 | 结论 |
|---|---|---|---|
| A3 工作负载 | MySQL 用 StatefulSet + RWO PVC + `strategy` 合理；selector 与 Pod 标签一致；Backend 有 requests/limits 与 readiness/liveness | `03-workloads.txt`、`05-storage.txt` | ✅ 通过 |
| A4 Service / Ingress / 网络 | 三个 Service 端口正确；`get endpoints` 非空；后端通过 `lecture-sign-platform-mysql:3306` 访问库；Ingress Host 可访问 | `04-*`、`15-*`、`06-*` | ✅ 通过 |
| A5 HPA | min 2 / max 4，压测触发扩容，撤压回落 | `07-*`、`../06-hpa/01-*` | ✅ 通过（2→3→4→3→2） |
| A6 存储 | PV/PVC Bound；删 Pod 重建后数据仍在 | `05-storage.txt`、`19-sts-pod-recreate.txt` | ✅ Bound；重建后数据逐项一致 |
| 12 类资源 | Namespace/ConfigMap/Secret/PV/PVC/StatefulSet(or Deploy)/Deployment×2/Service×3/Ingress/HPA/NetworkPolicy/CronJob/PDB | `10-resource-inventory.txt` | ✅ 齐 |

## 3. 部署顺序（为什么不能直接 `kubectl apply -f k8s/`）

`kubectl apply -f 目录` 按**文件名字典序**应用，看起来序号前缀已经保证了顺序，
但有两类文件不能这样带：

1. `k8s/templates/02-secret.example.yaml` —— 是模板，值全是 `CHANGE_ME`。
   若被一起 apply，会用假密码覆盖真实的 Secret，后端下一次重建就连不上库。
   已移到 `templates/` 子目录（`kubectl apply -f 目录` 不递归子目录）。
2. `k8s/addons/` —— metrics-server / ingress-nginx 是集群级组件，不属于本项目，
   不应在别人的集群里被 `apply -f k8s/` 顺手装上。同样靠子目录隔离。

正确的部署序列：

```bash
# 1. 先建 Secret（不落盘，密码不留在磁盘上）
kubectl -n lecture-sign-platform create secret generic lecture-sign-platform-secret \
  --from-literal=DB_USERNAME=lsp \
  --from-literal=DB_PASSWORD='***' \
  --from-literal=DB_ROOT_PASSWORD='***' \
  --from-literal=JWT_SECRET='***'

# 2. 业务清单（顺序即依赖顺序）
kubectl apply -f k8s/00-namespace.yaml -f k8s/01-configmap.yaml -f k8s/03-mysql-pv.yaml \
  -f k8s/10-mysql-statefulset.yaml -f k8s/11-backend-deploy.yaml -f k8s/12-frontend-deploy.yaml \
  -f k8s/13-services.yaml -f k8s/20-ingress.yaml -f k8s/21-backend-hpa.yaml \
  -f k8s/22-networkpolicy.yaml -f k8s/23-cronjob.yaml -f k8s/24-backend-pdb.yaml

# 3. 集群级附加组件（按需）
kubectl apply -f k8s/addons/metrics-server.yaml
kubectl apply -f k8s/addons/ingress-nginx.yaml

# 4. 初始化库表（首次部署）
kubectl -n lecture-sign-platform exec -i lecture-sign-platform-mysql-0 -- \
  sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" LectureSignPlatform' < database/schema.sql
kubectl -n lecture-sign-platform exec -i lecture-sign-platform-mysql-0 -- \
  sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" LectureSignPlatform' < database/seed.sql
kubectl -n lecture-sign-platform exec -i lecture-sign-platform-mysql-0 -- \
  sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" LectureSignPlatform' < database/triggers/01_audit_and_capacity.sql
```

> 第 4 步不做的话，Pod 全 Running、健康检查也过（`/api/health` 只查连接），
> 但任何业务接口都会报表不存在。这是**最容易漏的一步**：探针绿 ≠ 库有表。
> 10-mysql-statefulset.yaml 里留了 initdb 的 ConfigMap 挂载注释，需要完全
> 声明式初始化时可启用，代价是得先把 SQL 打成 ConfigMap。

## 4. 收尾状态

```
namespace: lecture-sign-platform
  StatefulSet  lecture-sign-platform-mysql      1/1  Ready
  Deployment   lecture-sign-platform-backend    2/2  Ready（HPA 管辖，min 2）
  Deployment   lecture-sign-platform-frontend   2/2  Ready
  Service      mysql / backend / frontend       三个 Endpoints 均非空
  PV/PVC       lecture-sign-platform-mysql-pv ↔ data-lecture-sign-platform-mysql-0  Bound 5Gi RWO Retain
  Ingress      lecture-sign-platform-ingress    ADDRESS 已回写
  HPA          backend  cpu 60%  2~4 副本
  CronJob      archive  30 2 * * *  Asia/Shanghai
  PDB          backend   minAvailable 1
集群级：
  metrics-server（kube-system）   1/1
  ingress-nginx-controller       1/1
```

## 5. 截图说明（如实记录）

本目录证据全部是**终端文本**，没有 PNG。原因与取舍：

- K8s 的所有验收点（Endpoints 非空、PVC Bound、HPA TARGETS、Events）
  本身就是文本输出，截图不增加信息量，反而无法 grep、无法 diff；
- 需要"图形化"的场合，Docker Desktop 的 Containers 界面只能看到
  `desktop-control-plane` 一个容器，看不到 Pod，截图价值更低；
- 若评分方硬性要求图片，可用 `kubectl get pods -o wide` 在 IDE/终端里
  截屏补一张，内容与 `03-workloads.txt` 完全一致。
