# evidence/06-hpa（owner: lqk）

> HPA 自动扩缩证据。每条记录：**采集时间、命令输出、观察结论**。当前本机未安装 minikube / metrics-server（见 `../00-环境前置状态-lqk.md`），H-1~H-7 为清单占位，真实压测与副本对比待环境就位后采集。

## 前置条件（缺一会导致指标 `<unknown>`）

1. `minikube addons enable metrics-server`，等待 1~2 分钟后 `kubectl top pods` 能出指标。
2. 后端 Deployment 容器声明 `resources.requests.cpu`（由 lhg 的 `11-backend-deploy.yaml` 填写）；HPA 的 CPU 利用率 = 实际用量 / requests 配额，没有 requests 分母为空。

## 待采集清单

| 编号 | 采集项 | 命令 | 期望观察 | 截图 / 文件 |
|---|---|---|---|---|
| H-1 | HPA 基线 | `kubectl -n lecture-sign-platform get hpa lecture-sign-platform-backend-hpa` | 副本 2~4，CPU 指标非 `<unknown>` | `01-hpa-baseline.png`（待补） |
| H-2 | HPA 详情 | `kubectl -n lecture-sign-platform describe hpa lecture-sign-platform-backend-hpa` | 目标 CPU 60%，扩缩策略与稳定窗口可见 | `02-hpa-describe.png`（待补） |
| H-3 | 资源指标 | `kubectl -n lecture-sign-platform top pods` | 各 Pod CPU / 内存可读出 | `03-top-pods.png`（待补） |
| H-4 | 压测前副本 | 压测前 `get deploy` / `get hpa` | 记录初始副本数 | `04-replicas-before.png`（待补） |
| H-5 | 压测 | 压测脚本对后端接口持续施压 | CPU 利用率越过 60% 阈值 | `05-load-output.txt`（待补） |
| H-6 | 扩容后副本 | 压测后再次 `get hpa` / `get pods` | 副本由 2 向 4 扩容，Pod 数增加 | `06-replicas-after.png`（待补） |
| H-7 | 撤压回落 | 停止压测，观察稳定窗口后副本回落 | 缩容按 5 分钟稳定窗口逐步回落 | `07-replicas-scale-down.png`（待补） |

## 压测脚本（占位，环境就位后补具体并发与时长）

```bash
# 示例：对后端健康 / 业务接口持续施压（按实际可访问地址调整）
# hey -n 2000 -c 50 http://lecture-sign-platform.course.local/api/health
# 或 ab -n 2000 -c 50 http://lecture-sign-platform.course.local/api/health
```

## 判据

- 扩容触发：CPU 利用率持续高于 60%；扩容策略 1 分钟窗口按当前副本 50% 往上加。
- 缩容谨慎：连续 5 分钟低于阈值才缩，避免抖动反复扩缩。
- 若 HPA 一直 `<unknown>`：先查 metrics-server 是否就绪、后端容器是否声明 `requests.cpu`。
