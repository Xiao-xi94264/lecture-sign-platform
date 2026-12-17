# evidence/02-compose（owner: lqk，zjx 补采 C-2/C-3/C-4 与 C-5 全量复验）

> **2026-12-18 更新（本轮交付版本）**：4 份证据均在 compose 实际运行中采集，且只对外暴露前端端口：
> - `01-compose-config.txt`：`docker compose --profile full --env-file .env.example config`（示例值渲染，证据中无真实密码）
> - `02-compose-up-and-ps.txt`：三服务 ps/健康状态、`docker port` 证明只有 frontend 发布端口、`/` 与 `/api/health` 均 200
> - `03-logs.txt`：mysql / backend / frontend 三份日志（含 "MySQL init process done"、"Tomcat started on port 8080"）
> - `04-volume-persistence.txt`：写标记 → `docker compose rm -sf mysql` → 重新 up → 标记与座位数不变
> - 本机 80 / 8081 端口被其他程序占用，实际以 `WEB_PORT=18080` 起前端，说明见 02 号文件头部

> Compose 部署证据。每条证据必须写清：**来源命令 / 页面、采集时间、观察结论**；截图存本目录，命令输出可贴 `.txt`。
> C-1、C-5 由 lqk 于 2026-12-08 在 VMware 虚拟机采集；C-2、C-3、C-4 由 zjx 于 2026-12-09 在 Windows + Docker Desktop 补采；C-5 由 zjx 于 2026-12-09 23:58 在 12 表 / 132 万行规模下做全量复验。

## 待采集清单

| 编号 | 采集项 | 命令 | 期望观察 | 截图 / 文件 |
|---|---|---|---|---|
| C-1 | 配置校验 | `docker compose config --quiet` | 三服务配置展开无报错，变量被正确替换 | `01-compose-config.txt`（**已采集**，退出码 0） |
| C-2 | 起服务 | `docker compose --profile full up -d --build` | mysql / backend / frontend 依次构建启动 | `02-compose-up.txt`（**已采集** 2026-12-09 23:58，从 `down` 裸状态重拉，完整记录 mysql→healthy→backend→healthy→frontend 的依赖链；终端日志替代截图） |
| C-3 | 服务状态 | `docker compose --profile full ps` | 三服务 running，健康检查 healthy | `03-compose-ps.txt`（**已采集** 2026-12-09 16:11，三服务均 `Up (healthy)`） |
| C-4 | 服务日志 | `docker compose logs --timestamps mysql` / `backend` / `frontend` | 无连续异常堆栈，后端连上数据库 | `04-logs-mysql.txt`、`04-logs-backend.txt`、`04-logs-frontend.txt`（**已采集** 2026-12-09 16:13） |
| C-5 | 数据卷持久化（A2 硬验收点） | 见下方命令 | 删 MySQL 容器重建后表与种子数据仍在 | `05-volume-rebuild.txt`（lqk，**已采集**，7 表小样本）＋ `06-volume-rebuild-full.txt`（zjx，**已采集**，12 表 / 1,327,097 行逐表精确一致） |

## C-5 数据卷验证命令

```bash
# 重建前：记录表与行数
docker compose exec mysql mysql -ulsp -p"$DB_PASSWORD" LectureSignPlatform \
  -e "SHOW TABLES; SELECT COUNT(*) FROM registration;"

# 停掉并删除 MySQL 容器（具名卷 mysql-data 不删）
docker compose stop mysql
docker compose rm -f mysql

# 重建并等待健康
docker compose up -d mysql

# 重建后：表与数据仍在即为通过
docker compose exec mysql mysql -ulsp -p"$DB_PASSWORD" LectureSignPlatform \
  -e "SHOW TABLES; SELECT COUNT(*) FROM registration;"
```

> 判据：删除的是容器，不是具名卷；`lecture-sign-platform-mysql-data` 保留，重建后数据不丢。

## C-5 两次验证的定位

| 文件 | 采集人 / 时间 | 环境 | 表数 | 行数 | 作用 |
|---|---|---|---|---|---|
| `05-volume-rebuild.txt` | lqk / 2026-12-08 | VMware Ubuntu 22.04 | 7 | 60 | 证明机制成立（当时的仓库形态） |
| `06-volume-rebuild-full.txt` | zjx / 2026-12-09 | Windows + Docker Desktop | 12 | 1,327,097 | 在满数据规模下复验，排除"行数太少丢了也看不出来" |

两次结论一致：`down`（不带 `-v`）后具名卷仍在，重建后逐表行数精确相等。

## 采集脚本

同目录 `collect-compose.sh` 已落盘（bash 语法已校验）：依次执行 C-2 `up -d --build`、C-3 `ps`、C-4 `logs --timestamps`，输出落 02~04 文本。前置：backend/frontend 镜像可构建（backend Dockerfile 归 zjx）。

> 注：本机 compose v2 不支持 `--progress` 全局参数，脚本与手工执行时均省略。
