#!/bin/bash
# HPA 压测脚本（owner: lqk，evidence/06-hpa）
# 前置：后端 Deployment 已部署、Ingress / hosts 解析就绪、metrics-server 就绪；
# 目标地址随 Ingress host 调整。压测前先记录初始副本（H-4），压测后对比副本（H-6）。
# 用法：./load-test.sh [URL] [CONCURRENCY] [REQUESTS]
set -u

URL="${1:-http://lecture-sign-platform.course.local/api/health}"
CONCURRENCY="${2:-50}"
REQUESTS="${3:-2000}"
OUT="$(dirname "$0")/05-load-output.txt"

echo "[$(date '+%Y-%m-%d %H:%M:%S')] load-test start url=$URL concurrency=$CONCURRENCY requests=$REQUESTS" | tee "$OUT"

if command -v hey >/dev/null 2>&1; then
  hey -n "$REQUESTS" -c "$CONCURRENCY" "$URL" | tee -a "$OUT"
elif command -v ab >/dev/null 2>&1; then
  ab -n "$REQUESTS" -c "$CONCURRENCY" "$URL" | tee -a "$OUT"
else
  echo "未找到压测工具 hey/ab，请先安装：sudo apt-get install -y apache2-utils（ab），或安装 hey" | tee -a "$OUT"
  exit 2
fi

echo "[$(date '+%Y-%m-%d %H:%M:%S')] load-test end" | tee -a "$OUT"