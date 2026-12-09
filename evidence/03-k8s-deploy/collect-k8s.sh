#!/usr/bin/env bash
# ============================================================
# evidence/03-k8s-deploy 采集脚本
# ============================================================
# 环境：Windows 11 + Docker Desktop 内置 Kubernetes（mode=kind，单节点）
#       kubectl v1.36.1 / 集群 v1.36.1
# 用法：bash evidence/03-k8s-deploy/collect-k8s.sh
#
# 前置（脚本不做，需人工先完成，见同目录 README）：
#   1) 集群已启动：docker desktop kubernetes status → State: running
#   2) Node 上的 hostPath 目录已改属主 999:999（mysql 容器以 uid 999 运行）
#   3) 业务镜像已导入节点 containerd（ctr import）
#   4) Secret 已用命令行创建（不落盘）
#
# 注意：本脚本只做**只读采集**与幂等 apply，不改集群状态。
set -uo pipefail

cd "$(dirname "$0")/../.." || exit 1
OUT="evidence/03-k8s-deploy"
NS="lecture-sign-platform"
mkdir -p "$OUT"

hdr() { echo; echo "===== $* ====="; }

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "kubectl  : $(kubectl version --client -o json 2>/dev/null | sed -n 's/.*"gitVersion": "\([^"]*\)".*/\1/p' | head -1)"
  hdr "集群上下文"
  kubectl config current-context
  kubectl config view --minify -o jsonpath='{.clusters[0].cluster.server}{"\n"}'
  hdr "节点"
  kubectl get nodes -o wide
  hdr "节点容量与已分配"
  kubectl describe node desktop-control-plane | sed -n '/^Capacity:/,/^System Info:/p'
  kubectl describe node desktop-control-plane | sed -n '/^Allocated resources:/,/^Events:/p'
} > "$OUT/01-cluster-info.txt" 2>&1

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  echo "说明：按序号显式 apply（幂等），不含 templates/ 与 addons/"
  echo
  for f in 00-namespace 01-configmap 03-mysql-pv 10-mysql-statefulset \
           11-backend-deploy 12-frontend-deploy 13-services 20-ingress \
           21-backend-hpa 22-networkpolicy 23-cronjob 24-backend-pdb; do
    echo "--- kubectl apply -f k8s/$f.yaml"
    kubectl apply -f "k8s/$f.yaml" 2>&1
  done
} > "$OUT/02-apply.txt" 2>&1

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  hdr "StatefulSet（MySQL）"
  kubectl -n "$NS" get sts -o wide
  hdr "Deployment（backend / frontend）"
  kubectl -n "$NS" get deploy -o wide
  hdr "Pod（含节点、IP）"
  kubectl -n "$NS" get pods -o wide
  hdr "Pod 标签（与被 Service selector 匹配的键）"
  kubectl -n "$NS" get pods --show-labels
  hdr "接管关系 ownerReferences"
  kubectl -n "$NS" get pods -o jsonpath='{range .items[*]}{.metadata.name}{"  ←  "}{.metadata.ownerReferences[0].kind}{"/"}{.metadata.ownerReferences[0].name}{"\n"}{end}'
} > "$OUT/03-workloads.txt" 2>&1

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  hdr "Service"
  kubectl -n "$NS" get svc -o wide
  hdr "Endpoints（A4 硬验收点：必须非空）"
  kubectl -n "$NS" get endpoints
  hdr "EndpointSlice（v1.33+ 的正式形态）"
  kubectl -n "$NS" get endpointslice 2>&1
  hdr "Service 详情：mysql"
  kubectl -n "$NS" describe svc lecture-sign-platform-mysql | sed -n '/^Selector:/,/^Events:/p'
} > "$OUT/04-services-endpoints.txt" 2>&1

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  hdr "PersistentVolume（静态 PV，Retain）"
  kubectl get pv
  hdr "PersistentVolumeClaim（由 volumeClaimTemplates 生成）"
  kubectl -n "$NS" get pvc
  hdr "PV ↔ PVC 绑定关系"
  kubectl get pv -o jsonpath='{range .items[*]}{.metadata.name}{"  →  claim: "}{.spec.claimRef.namespace}{"/"}{.spec.claimRef.name}{"  status="}{.status.phase}{"\n"}{end}'
  hdr "PVC 详情（卷名、容量、storageClass）"
  kubectl -n "$NS" describe pvc data-lecture-sign-platform-mysql-0 | sed -n '/^Name:/,/^Events:/p'
  hdr "Node 上 hostPath 目录的实际属主"
  # MSYS_NO_PATHCONV=1：Git Bash 会把 /data/... 当成 Windows 路径改写成本地盘符，
  # 导致 stat 报 "No such file or directory"。必须关掉路径转换。
  MSYS_NO_PATHCONV=1 docker exec --user root desktop-control-plane \
    stat -c '%n  uid=%u gid=%g mode=%a' /data/lecture-sign-platform/mysql 2>&1
} > "$OUT/05-storage.txt" 2>&1

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  hdr "IngressClass"
  kubectl get ingressclass
  hdr "Ingress"
  kubectl -n "$NS" get ingress
  hdr "Ingress 详情"
  kubectl -n "$NS" describe ingress lecture-sign-platform-ingress | sed -n '/^Name:/,/^Events:/p'
  hdr "Ingress 控制器 Pod"
  kubectl -n ingress-nginx get pods -o wide
} > "$OUT/06-ingress.txt" 2>&1

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  hdr "HPA"
  kubectl -n "$NS" get hpa
  hdr "HPA 详情（含事件）"
  kubectl -n "$NS" describe hpa lecture-sign-platform-backend-hpa
  hdr "当前 Pod 资源实测（metrics-server 提供）"
  kubectl -n "$NS" top pods
  hdr "metrics-server"
  kubectl -n kube-system get pods -l k8s-app=metrics-server
  kubectl get apiservice v1beta1.metrics.k8s.io
} > "$OUT/07-hpa-metrics.txt" 2>&1

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  hdr "NetworkPolicy 列表"
  kubectl -n "$NS" get networkpolicy
  hdr "逐条规则详情"
  for p in default-deny-all allow-frontend-from-ingress allow-backend-from-frontend allow-mysql-from-backend; do
    echo "----- $p"
    kubectl -n "$NS" describe networkpolicy "$p" | sed -n '/^Name:/,/^$/p'
  done
  hdr "CNI 插件（决定策略是否真的被执行）"
  kubectl -n kube-system get pods | grep -i "kindnet\|calico\|cilium" || true
} > "$OUT/08-networkpolicy.txt" 2>&1

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  hdr "CronJob"
  kubectl -n "$NS" get cronjob
  hdr "CronJob 详情"
  kubectl -n "$NS" describe cronjob lecture-sign-platform-archive | sed -n '/^Name:/,/^Events:/p'
  hdr "Job（含手动触发的一次）"
  kubectl -n "$NS" get job
  hdr "PodDisruptionBudget"
  kubectl -n "$NS" get pdb
  kubectl -n "$NS" describe pdb lecture-sign-platform-backend-pdb | sed -n '/^Name:/,/^Events:/p'
} > "$OUT/09-cronjob-pdb.txt" 2>&1

{
  echo "采集时间：$(date '+%Y-%m-%d %H:%M:%S %Z')"
  hdr "命名空间内全部资源类型一览"
  for r in ns sts deploy pods svc endpoints pvc ingress hpa networkpolicy cronjob job pdb; do
    echo "----- $r"
    kubectl -n "$NS" get "$r" 2>&1 | head -12
  done
  hdr "kubectl get all"
  kubectl -n "$NS" get all
} > "$OUT/10-resource-inventory.txt" 2>&1

echo "采集完成，输出在 $OUT："
ls -1 "$OUT"/*.txt | sed 's/^/  /'
