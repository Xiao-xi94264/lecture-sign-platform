#!/bin/bash
# Compose 起服务 / 状态 / 日志采集脚本（owner: lqk，evidence/02-compose）
# 前置：backend/frontend 镜像已可构建（backend Dockerfile 归 zjx）；MySQL 单服务不受此限。
# 用法：在仓库根或本目录均可执行；输出落 02~04 文本，截图另存同名 .png。
set -u

OUT="$(dirname "$0")"
ROOT="$(cd "$OUT/../.." && pwd)"
cd "$ROOT"

# C-2 起服务（full profile 构建并后台启动三服务）
echo "===== C-2 docker compose --profile full up -d --build ====="
docker compose --profile full up -d --build 2>&1 | tee "$OUT/02-compose-up.txt"

# C-3 服务状态
echo "===== C-3 docker compose ps ====="
docker compose ps 2>&1 | tee "$OUT/03-compose-ps.txt"

# C-4 服务日志（带时间戳）
echo "===== C-4 logs mysql / backend / frontend ====="
docker compose logs --timestamps mysql > "$OUT/04-logs-mysql.txt" 2>&1
docker compose logs --timestamps backend > "$OUT/04-logs-backend.txt" 2>&1
docker compose logs --timestamps frontend > "$OUT/04-logs-frontend.txt" 2>&1

echo "采集完成：检查后端是否连上数据库、有无连续异常堆栈；截图对照 README。"