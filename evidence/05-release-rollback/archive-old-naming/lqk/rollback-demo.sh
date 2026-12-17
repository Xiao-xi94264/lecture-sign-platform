#!/bin/bash
# 发布 / 异常发布 / 回滚 / 扩缩容演练脚本（owner: lqk，evidence/05-release-rollback/lqk）
# 前置：后端 Deployment 已部署、lsp-api:v1/v2 镜像已构建并导入集群、metrics-server 就绪。
# 用法：./rollback-demo.sh            按 R-1~R-7 顺序演练；每步输出追加到 rollback-demo.log
# 说明：本脚本只固化命令序列，不预填实测结果；截图另存 01-before.png ... 07-scale.png。
set -u

NS="lecture-sign-platform"
DEP="lecture-sign-platform-backend"
OUT="$(dirname "$0")/rollback-demo.log"
K="kubectl -n $NS"

log(){ echo "[$(date '+%Y-%m-%d %H:%M:%S')] $*" | tee -a "$OUT"; }

if ! $K get deploy "$DEP" >/dev/null 2>&1; then
  log "前置未就绪：Deployment $DEP 不存在，先完成镜像构建与集群部署后再跑本脚本。"
  exit 2
fi

: > "$OUT"
log "===== R-1 变更前基线：副本数与镜像 tag ====="
$K get deploy "$DEP" -o wide | tee -a "$OUT"

log "===== R-2 滚动发布 v1 -> v2 ====="
$K set image deploy/"$DEP" api=lsp-api:v2 | tee -a "$OUT"

log "===== R-3 发布状态：等待滚动完成 ====="
$K rollout status deploy/"$DEP" | tee -a "$OUT"

log "===== R-4 历史版本：应可见 v1 / v2 两个 revision ====="
$K rollout history deploy/"$DEP" | tee -a "$OUT"

log "===== R-5 异常发布：不存在标签 v9，观察 ImagePullBackOff ====="
$K set image deploy/"$DEP" api=lsp-api:v9 | tee -a "$OUT"
sleep 10
$K get pods -l app.kubernetes.io/name=lecture-sign-platform-backend -o wide | tee -a "$OUT"

log "===== R-6 回滚到上一可用版本 ====="
$K rollout undo deploy/"$DEP" | tee -a "$OUT"
$K rollout status deploy/"$DEP" | tee -a "$OUT"

log "===== R-7 手动扩缩容：副本数调到 2 ====="
$K scale deploy/"$DEP" --replicas=2 | tee -a "$OUT"
$K get deploy "$DEP" | tee -a "$OUT"

log "===== 演练结束：对照 README 补 R-1~R-7 截图 ====="