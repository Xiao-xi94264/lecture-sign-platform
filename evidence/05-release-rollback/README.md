# evidence/05-release-rollback

> **2026-12-18 更新（本轮交付版本）**：正式证据在 `g12/`，均为 minikube（K8s v1.31.0）真实采集：
> - `g12/01-rollout-v2.txt`：v1→v2 滚动发布，含变更前/中/后 Pod 与 RS、`rollout status`、`rollout history`、发布后健康接口 200
> - `g12/02-bad-release-and-undo.txt`：异常发布（`g12-api:v9` 不存在）→ `ImagePullBackOff` + Events → `rollout undo` → 恢复；含"业务未中断"证据（旧副本仍在 Endpoints）
> - 旧的 `zjx/`、`lqk/` 已移入 `archive-old-naming/`（当时 Namespace 为旧的 lecture-sign-platform）

> 发布 / 异常发布 / 回滚。要求：每人独立跑一遍，答辩会随机让人复述命令序列。
> 本目录下按人分目录，各交各的。

## 目录状态

| 目录 | 采集人 | 状态 | 内容 |
|---|---|---|---|
| `zjx/` | zjx | ✅ 已在真实集群跑通（2026-12-10） | 滚动发布 v1→v2、异常发布 v9、rollout undo |
| `lqk/` | lqk | 🟡 清单与脚本已就位，待在 lqk 环境执行 | `README.md` 的 R-1~R-7 清单 + `rollback-demo.sh` |

## zjx 份实测结果（`zjx/`）

环境：minikube v1.34.0 / Kubernetes v1.31.0，backend 4 副本（HPA 已扩容）。
kind 时代用旧镜像名 `lsp-api:*` 的记录已移入 `archive-old-naming/`，现行命中在 `g12/`。

| 编号 | 环节 | 文件 | 实测 |
|---|---|---|---|
| R-1 | 变更前基线 | `zjx/01-rollout-v2.txt` | 旧 RS `57894c4f6b` 4/4，镜像 `lsp-api:v1` |
| R-2 | 滚动发布 v1→v2 | 同上 | `set image` 后新 RS `54c55cbd59` 逐步起，旧 RS 逐步归零 |
| R-3 | 发布状态 | 同上 | `rollout status` 依次打印 `2/4 → 3/4 → 1 old pending → 3 of 4 available`，最后 successfully rolled out |
| R-4 | 历史版本 | 同上 | `rollout history` 列出 revision 1 / 2 |
| R-5 | 异常发布 | `zjx/02-bad-release-and-undo.txt` | `lsp-api:v9` → `ErrImagePull` → `ImagePullBackOff`，Events 有完整拉取失败原因；**旧 3 副本仍在 Endpoints 中，服务未中断** |
| R-6 | 回滚 | 同上 | `rollout undo` 后 4/4 回到 `lsp-api:v2`，`/api/health` 200 |
| R-7 | 手动扩缩 | `../06-hpa/01-hpa-lifecycle.txt` | 副本扩缩由 HPA 驱动完成（2→4→2）；手动 `scale` 会被 HPA 在 30s 内覆盖，因此本项目不演示手动 scale |

## 本次实测暴露的三个真问题（都已修）

1. **`kubectl apply` 与 HPA 抢 `spec.replicas`。**
   `11-backend-deploy.yaml` 原本写死 `replicas: 1`，每次 apply 都会把 HPA 刚扩到的
   4 副本打回 1，然后 HPA 再拉回 2，`get deploy` 长期显示 `1/2`，有一个 Pod
   反复终止。已移除该字段，副本数由 HPA 独占。

2. **v2 镜像是 tag 出来的，不是新构建。**
   `docker tag lsp-api:v1 lsp-api:v2` 只改了标签，镜像内容与 v1 完全相同。
   这足以验证发布/回滚**流程**，但不能声称"v2 有新功能"。真实 v2 应由 CI
   重新 `mvn package` 出 jar 再构建镜像。这是本次演练的**已知简化**。

3. **异常发布期间服务为何没挂。**
   不是运气——`RollingUpdate` 默认 `maxUnavailable: 25%`，4 副本时最多动 1 个，
   新 RS 的 Pod 卡在 ImagePullBackOff 后滚动就停在那里，旧 RS 的 Pod 不会被继续删除。
   `get endpoints` 可以验证：故障期间仍有 3 个地址，所以流量照常进来。
   这条要能讲出来，否则"服务没挂"会被当成"没真做异常发布"。

## 镜像准备（复现前置）

kind 节点的 containerd 与宿主 Docker 不共享镜像存储，v2 必须手工导入：

```bash
docker tag lsp-api:v1 lsp-api:v2
docker save lsp-api:v2 | docker exec -i --user root desktop-control-plane ctr -n k8s.io images import -
docker exec --user root desktop-control-plane ctr -n k8s.io images ls -q | grep lsp-api
```

`v9` 故意**不导入**——它就是要拉不到，用来触发 ImagePullBackOff。

## 要点

- 镜像标签必须带版本号（v1 / v2），禁止 latest；否则 `rollout undo` 没有历史版本可回。
- `rollout undo` 会把当前 revision 改成"上一个"，并新增一个 revision 号，
  所以 history 里会看到 1 / 3 / 4 而不是 1 / 2 / 3，这是正常现象。
- 回滚不会删除 ImagePullBackOff 的 RS，它留在那里、副本数为 0，便于事后查证。
- 每步记录时间，便于在 `docs/operation-record.md` 回填对应证据编号。
