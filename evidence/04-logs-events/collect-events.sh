#!/bin/bash
# MySQL 日志与集群 Events 采集脚本（owner: lqk，evidence/04-logs-events）
# 前置：项目已部署到集群，MySQL Deployment 与 PVC 就绪；否则脚本前置检查退出，不伪造输出。
# 用法：./collect-events.sh   输出分别落 01~04 文本，截图另存同名 .png。
set -u

NS="lecture-sign-platform"
MAPPED_NAME="lecture-sign-platform-mysql"
OUT="$(dirname "$0")"
K="kubectl -n $NS"

if ! $K get deploy "$MAPPED_NAME" >/dev/null 2>&1; then
  echo "前置未就绪：Deployment $MAPPED_NAME 不存在，待集群部署后再采集 E-1~E-4。"
  exit 2
fi

# E-1 MySQL Pod 状态与重启次数
$K get pods -l app.kubernetes.io/name="$MAPPED_NAME" -o wide | tee "$OUT/01-mysql-pod.txt"

# E-2 MySQL 日志（最近 100 行）
$K logs deploy/"$MAPPED_NAME" --tail=100 | tee "$OUT/02-mysql-logs.txt"

# E-3 Pod 事件（describe）：自动取首个 MySQL Pod
POD=$($K get pods -l app.kubernetes.io/name="$MAPPED_NAME" -o jsonpath='{.items[0].metadata.name}' 2>/dev/null)
if [ -n "${POD:-}" ]; then
  $K describe pod "$POD" | tee "$OUT/03-mysql-describe.txt"
else
  echo "未找到 MySQL Pod，跳过 describe。" | tee "$OUT/03-mysql-describe.txt"
fi

# E-4 集群 Events 按时间排序
$K get events --sort-by=.lastTimestamp | tee "$OUT/04-events.txt"

echo "采集完成：对照 README 补 01~04 截图；观察有无 Unhealthy / FailedMount / OOMKilled / BackOff。"