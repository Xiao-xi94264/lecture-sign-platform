#!/bin/bash
# 日志 / Pod / Events 采集脚本（evidence/04-logs-events，对应验收 4.4）
#
# 用法：bash collect-events.sh
# 前置：项目已部署到集群（Namespace enterprise-g12 已 apply、三个 Deployment 已就绪），
#       否则脚本前置检查直接退出，**不生成任何占位文件**，避免出现"伪造证据"。
#
# 每份输出文件头部都会自动写入：来源命令、采集时间、执行者，满足"每份证据写清三要素"。
set -u

NS="enterprise-g12"
OUT="$(cd "$(dirname "$0")" && pwd)"
K="kubectl -n $NS"

if ! $K get deploy g12-backend >/dev/null 2>&1; then
  echo "前置未就绪：Deployment g12-backend 不存在（Namespace $NS）。"
  echo "先执行：kubectl apply -f k8s/00-namespace.yaml -f k8s/01-configmap.yaml ... 再回采。"
  exit 2
fi

stamp() { date '+%Y-%m-%d %H:%M:%S %Z'; }
header() {
  local file="$1"; shift
  {
    echo "=========== 证据头部 ==========="
    echo "来源命令：$*"
    echo "采集时间：$(stamp)"
    echo "执行者：$(whoami)@$(hostname)"
    echo "上下文：kubectl config current-context = $(kubectl config current-context 2>/dev/null)"
    echo "================================="
    echo
  } > "$file"
}

echo "== E-1 Pod 状态 =="
f="$OUT/01-pods.txt"; header "$f" "kubectl -n $NS get pods -o wide"
$K get pods -o wide >> "$f" 2>&1

echo "== E-2 后端日志 =="
f="$OUT/02-logs-backend.txt"; header "$f" "kubectl -n $NS logs deploy/g12-backend --tail=200 --timestamps"
$K logs deploy/g12-backend --tail=200 --timestamps >> "$f" 2>&1

echo "== E-3 前端日志 =="
f="$OUT/03-logs-frontend.txt"; header "$f" "kubectl -n $NS logs deploy/g12-frontend --tail=100 --timestamps"
$K logs deploy/g12-frontend --tail=100 --timestamps >> "$f" 2>&1

echo "== E-4 MySQL 日志 =="
f="$OUT/04-logs-mysql.txt"; header "$f" "kubectl -n $NS logs deploy/g12-mysql --tail=200 --timestamps"
$K logs deploy/g12-mysql --tail=200 --timestamps >> "$f" 2>&1

echo "== E-5 describe pod（后端）=="
f="$OUT/05-describe-backend.txt"
header "$f" "kubectl -n $NS describe pod -l app.kubernetes.io/name=g12-backend"
$K describe pod -l app.kubernetes.io/name=g12-backend >> "$f" 2>&1

echo "== E-6 Events（按时间排序）=="
f="$OUT/06-events.txt"; header "$f" "kubectl -n $NS get events --sort-by=.lastTimestamp"
$K get events --sort-by=.lastTimestamp >> "$f" 2>&1

echo "== E-7 工作负载 / 服务 / 存储快照 =="
f="$OUT/07-inventory.txt"
header "$f" "kubectl -n $NS get deployment,service,endpoints,pvc"
$K get deployment,service,endpoints,pvc >> "$f" 2>&1

echo "== E-8 --previous 有无历史容器（如实记录返回值）=="
f="$OUT/08-previous-check.txt"
header "$f" "kubectl -n $NS logs deploy/g12-backend --previous --tail=50"
$K logs deploy/g12-backend --previous --tail=50 >> "$f" 2>&1
{
  echo
  echo "观察结论：若上方为 'previous terminated container ... not found'，说明该 Pod 无重启历史，"
  echo "不存在上一个容器实例，因此没有 --previous 日志可采集；这不是缺项，原因见本目录 README 第二节。"
} >> "$f"

echo "== E-9 脱敏自查（只提示，不自动改写）=="
if grep -rIn -E 'eyJ[A-Za-z0-9_-]{10,}|change_me_root|JWT_SECRET=[^$]' "$OUT"/*.txt 2>/dev/null | head -20; then
  echo "⚠️ 上面命中的行含疑似 Token/密码，入库前请手工脱敏。"
else
  echo "未见 Token / 真实密码痕迹。"
fi

echo
echo "采集完成，文件：01-pods / 02-logs-backend / 03-logs-frontend / 04-logs-mysql /"
echo "            05-describe-backend / 06-events / 07-inventory / 08-previous-check"
echo "下一步：逐份在文件末尾补一行「观察结论」，再提交。"