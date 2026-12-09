# evidence/05-release-rollback/lqk（lqk 个人份）

> 发布 / 异常发布 / 回滚 / 扩缩容，每人独立跑一遍，答辩会随机让人复述命令序列。
> 每条记录：**变更前 → 变更中 → 变更后**的命令、时间、输出。当前本机未安装 kubectl / minikube（见 `../../00-环境前置状态-lqk.md`），R-1~R-7 为清单占位，真实输出待集群环境就位后采集。

## 待采集清单

| 编号 | 环节 | 命令 | 观察 / 判据 | 截图 |
|---|---|---|---|---|
| R-1 | 变更前基线 | `kubectl -n lecture-sign-platform get deploy lecture-sign-platform-backend` | 记录初始副本数与镜像 tag | `01-before.png`（待补） |
| R-2 | 滚动发布 v1 → v2 | `kubectl set image deploy/lecture-sign-platform-backend api=lsp-api:v2 -n lecture-sign-platform` | 新副本逐步就绪，旧副本逐步退出 | `02-set-image-v2.png`（待补） |
| R-3 | 发布状态 | `kubectl rollout status deploy/lecture-sign-platform-backend -n lecture-sign-platform` | 成功返回，无卡住 | `03-rollout-status.png`（待补） |
| R-4 | 历史版本 | `kubectl rollout history deploy/lecture-sign-platform-backend -n lecture-sign-platform` | 能看到 v1 / v2 两个 revision | `04-rollout-history.png`（待补） |
| R-5 | 异常发布（不存在标签） | `kubectl set image deploy/lecture-sign-platform-backend api=lsp-api:v9 -n lecture-sign-platform` | 出现 ImagePullBackOff，Events 记录拉取失败 | `05-imagepullbackoff.png`（待补） |
| R-6 | 回滚 | `kubectl rollout undo deploy/lecture-sign-platform-backend -n lecture-sign-platform` | 回到上一可用版本，Pod 恢复 Running | `06-rollout-undo.png`（待补） |
| R-7 | 手动扩缩 | `kubectl scale deploy/lecture-sign-platform-backend --replicas=2 -n lecture-sign-platform` | 副本数按目标调整 | `07-scale.png`（待补） |

## 要点

- 镜像标签必须带版本号（v1 / v2），禁止 latest；否则 `rollout undo` 没有历史版本可回。
- 异常发布用 `v9` 这类不存在的标签，用于观察 ImagePullBackOff 与 Events 表现，不是真的发版。
- 每步记录时间，便于在 `docs/operation-record-lqk.md` 第 11 条回填对应证据编号。

## 演练脚本

同目录 `rollback-demo.sh` 已落盘（bash 语法已校验）：按 R-1~R-7 顺序跑基线 → v1→v2 → rollout status/history → v9 异常 → undo → 手动扩缩，输出追加到 `rollback-demo.log`。前置：后端 Deployment 已部署、`lsp-api:v1/v2` 镜像已导入集群。
