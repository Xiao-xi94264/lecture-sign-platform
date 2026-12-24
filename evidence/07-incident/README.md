# evidence/07-incident

> **2026-12-18 更新（本轮交付版本）**：工单 INC-G12-001（F2）的正式证据在 `g12/`：
> - `g12/01-inject-and-symptom.txt`：注入 selector typo → Ingress 侧 **503**、Endpoints `<none>`、Pod 仍 Running
> - `g12/02-fix-and-recover.txt`：patch 回 selector → Endpoints 恢复、`/api/health` 200、经 Ingress 登录拿到 JWT
> - 旧的 `zjx/` 已移入 `archive-old-naming/`（旧 Namespace + 旧编号 INC-LSP-001）
> - 七段式正文见 `docs/incident-record.md`，附录 D 是本轮 minikube 现场时间线

> 故障演练证据。工单见 `docs/incident-record.md`（INC-G12-001｜F2 服务路由故障）。
> F2 的定义：**Service 的 selector 与 Pod 标签不一致**，导致 Endpoints 为空，
> 请求无处可去。本项目已按工单在真实集群完整复现并修复。

## 组号与故障类型的对应

课程要求按「组号 mod 5」抽故障类型：`12 mod 5 = 2` → **F2 服务路由故障**。本组正是 F2，未跑错题。

## 目录状态

| 目录 | 采集人 | 状态 | 内容 |
|---|---|---|---|
| `g12/` | 兰华贵 | ✅ 本轮交付证据（2026-12-18，minikube） | 注入 → 现象 → 诊断 → 修复 → 恢复，41 秒 |
| `archive-old-naming/` | zjx | 归档（2026-12-10，旧命名空间） | 早期演练，Namespace 与编号均为旧口径，仅作历史留存 |

## 演练记录（`g12/`）

| 文件 | 覆盖的工单章节 | 内容 |
|---|---|---|
| `g12/01-inject-and-symptom.txt` | 一、业务现象；二、状态检查 | patch selector 成 `g12-backend-typo` → `endpoints g12-backend` 变 `<none>` → Ingress 侧 `/api/health` 503；Pod 全 Running，证明不是应用崩溃；selector 与 Pod 标签逐字对比 |
| `g12/02-fix-and-recover.txt` | 五、最小修复；六、恢复验证 | patch 回 selector → Endpoints 恢复两个 IP → `/api/health` 200 且 `database: UP` → 经 Ingress 登录拿到 JWT |

## 实测时间线（工单要求"从发现到恢复"的时间）

**本轮（2026-12-18，minikube，enterprise-g12）**

| 时刻 | 事件 |
|---|---|
| 01:22:05 | 注入故障：patch `g12-backend` 的 selector 为 `g12-backend-typo` |
| 01:22:1x | `endpoints g12-backend` → `<none>`；`GET /` 仍 200，`GET /api/health` → **503** |
| 01:22:39 | patch 回正确 selector |
| 01:22:45 | Endpoints 恢复 `10.244.0.35:8080`、`10.244.0.36:8080`（约 6 秒） |
| 01:22:46 | `/api/health` → **200**，`database: UP`，登录拿到 JWT |

**从注入到业务恢复约 41 秒**（其中 Endpoints 自愈约 6 秒）。

**历史（2026-12-10，旧命名空间，已归档到 `archive-old-naming/`）**

| 时刻 | 事件 |
|---|---|
| 00:29:53 | 注入故障（patch 两个 Service 的 selector） |
| 00:29:58 | Endpoints 变 `<none>`；`GET /` 仍 200，`GET /api/health` → **503** |
| 00:30:13 | 重新 apply `13-services.yaml` |
| 00:30:19 | `/api/health` → **200**，`database: UP` |

**历史那次 26 秒**。工单里 lhg 首次演练记录是 7 分钟，差异原因是：
本次已知根因（照着工单演），而首次是"发现问题 → 定位"的过程。
两个数字都要保留——一个是演练最快路径，一个是真实定位耗时，答辩时都要能解释。

## 一处必须修正的细节：502 还是 503

工单原文写的是"`502 Bad Gateway`"，本次实测经 Ingress 返回的是 **503**：

```
GET /            → HTTP 200
GET /api/health  → HTTP 503
```

原因是两者的判定位置不同：

| 场景 | 返回 | 由谁产生 |
|---|---|---|
| Service 的 Endpoints **为空** | **503** Service Temporarily Unavailable | Ingress 控制器在转发前就发现"没有可用上游"，直接回 503，请求根本没发出去 |
| Endpoints 有地址，但目标进程**不响应** | **502** Bad Gateway | 请求已转发到上游，上游连接被拒/重置，反向代理回 502 |

本项目两条链路都会用到，所以两个码都可能出现：
- 走 Ingress 的 `/api` 规则 → 无 Endpoints → **503**
- 走前端 Nginx 内部反代（它在浏览器侧是"上游"）→ 同样无 Endpoints → **502**

浏览器看到的是前端返回的 502（因为浏览器请求的是 `/`，由前端 Nginx 反代 `/api`），
而直接 curl Ingress 看到的是 503。**两个都对，取决于从哪一层看。**

## 分层判断（这是本工单最值钱的一段）

现象"**页面出得来、接口出不来**"，一步就能砍掉一半排查范围：

```
/b  返回 200  →  Ingress → 前端 Service → 前端 Pod  这条链是通的
/api 返回 5xx →  问题在前端到后端这一段（或后端到数据库这一段）
```

再往下靠 Endpoints 一锤定音：`<none>` 说明 Service 找不到人，
而不是"人找到了但活干不好"（那会是 500 / 超时，Endpoints 非空）。

## 现场排查三条命令（三分钟内定位）

```bash
kubectl get pods -n enterprise-g12 -o wide        # Pod 是否 Running（排除应用崩溃）
kubectl get endpoints -n enterprise-g12           # 关键：<none> 就是本次故障
kubectl get pods -n enterprise-g12 --show-labels  # 与 kubectl get svc g12-backend -o yaml 的 selector 对比
```

第三条是**根因**判定：把 Service 的 `spec.selector` 和 Pod 的实际标签逐字对照，
本次是 `app.kubernetes.io/name=g12-backend-typo` vs Pod 上的 `g12-backend`，一眼就能看出多了个后缀。

## 一个容易踩空的点

修复时**不需要重启任何 Pod**。Endpoints 由 EndpointSlice 控制器持续监听
Service 与 Pod 的变化自动维护，selector 一改回，几秒内地址列表就回来了。
很多人故障时第一反应是 `delete pod` 或者 `rollout restart`，那是在治症状不是治根因，
还会把"应用本来就没事"这件事变得难以证明。

## 预防措施

1. Service 的 selector 与 Deployment 的 `template.metadata.labels` 用**同一个键值**，
   且都在同一个清单文件里相邻维护（本项目 `13-services.yaml` 顶部已写明这点）。
2. 部署后统一跑一次 `kubectl get endpoints` 作为准入检查，`<none>` 即视为部署失败。
3. 该检查已写进 `docs/runbook.md` 的部署后验证步骤与 `03-k8s-deploy/README.md` 的收尾清单。
