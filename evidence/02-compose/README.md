# evidence/02-compose（owner: lqk，zjx 补采 C-3/C-4）

> Compose 部署证据。每条证据必须写清：**来源命令 / 页面、采集时间、观察结论**；截图存本目录，命令输出可贴 `.txt`。
> C-1、C-5 由 lqk 于 2026-12-08 在 VMware 虚拟机采集；C-3、C-4 由 zjx 于 2026-12-09 在 Windows + Docker Desktop 补采（服务已处于运行态，故为运行态快照而非启动过程）。

## 待采集清单

| 编号 | 采集项 | 命令 | 期望观察 | 截图 / 文件 |
|---|---|---|---|---|
| C-1 | 配置校验 | `docker compose config --quiet` | 三服务配置展开无报错，变量被正确替换 | `01-compose-config.txt`（**已采集**，退出码 0） |
| C-2 | 起服务 | `docker compose --profile full up -d --build` | mysql / backend / frontend 依次构建启动 | `02-compose-up.png`（**未留存**：服务已于 12-09 处于 running 状态，启动过程未单独截图；构建日志见 `../01-image/01-images-list.txt` 的镜像创建时间） |
| C-3 | 服务状态 | `docker compose --profile full ps` | 三服务 running，健康检查 healthy | `03-compose-ps.txt`（**已采集** 2026-12-09 16:11，三服务均 `Up (healthy)`） |
| C-4 | 服务日志 | `docker compose logs --timestamps mysql` / `backend` / `frontend` | 无连续异常堆栈，后端连上数据库 | `04-logs-mysql.txt`、`04-logs-backend.txt`、`04-logs-frontend.txt`（**已采集** 2026-12-09 16:13） |
| C-5 | 数据卷持久化（A2 硬验收点） | 见下方命令 | 删 MySQL 容器重建后表与种子数据仍在 | `05-volume-rebuild.txt`（**已采集**，7 表前后行数一致；重建前后截图待环境补） |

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

## 采集脚本

同目录 `collect-compose.sh` 已落盘（bash 语法已校验）：依次执行 C-2 `up -d --build`、C-3 `ps`、C-4 `logs --timestamps`，输出落 02~04 文本。前置：backend/frontend 镜像可构建（backend Dockerfile 归 zjx）。
