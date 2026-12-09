# evidence/01-image（owner: zjx 补采）

> 镜像构建证据。每条证据写清：**来源命令、采集时间、观察结论**。
> 2026-12-09 16:12 由 zjx 在 Windows 11 + Docker Desktop（WSL2）采集，服务已处于运行态。

## 采集清单

| 编号 | 采集项 | 命令 | 观察结论 | 文件 |
|---|---|---|---|---|
| I-1 | 镜像清单与体积 | `docker images \| grep lsp` | `lsp-api:v1` 542MB、`lsp-web:v1` 75.5MB，均为合并后代码重建 | `01-images-list.txt`、`02-images-zjx.txt`（**已采集**） |
| I-2 | 后端镜像关键配置 | `docker image inspect lsp-api:v1` | `User=lsp`（uid/gid 1001，非 root）；入口 `sh -c exec java $JAVA_OPTS -jar /app/app.jar`；HEALTHCHECK `curl /api/health`；基础镜像 `eclipse-temurin:17.0.13_11-jre-jammy` | 同上 |
| I-3 | 前端镜像关键配置 | `docker image inspect lsp-web:v1` | 入口 `/docker-entrypoint.sh`；HEALTHCHECK `wget /healthz`；nginx:alpine 托管 | 同上 |
| I-4 | 构建耗时对比 | `docker build` 前后对比 | 首次构建 30 分钟未完成（拉基础镜像约 250KB/s）；写入阿里云 Maven 镜像源后降至 4m09s | 待补终端截图 `02-build-time.png` |
| I-5 | `.dockerignore` 生效 | `docker build` 日志 | `target/`、`.git/`、IDE 配置、`application-local.yml`、`mvnw` 未进入构建上下文 | 待补 `03-dockerignore.png` |

## 两条值得写进报告的构建决策

1. **Maven 镜像源必须写进 Dockerfile 的 build 阶段**（`/root/.m2/settings.xml` 指向阿里云 public）。
   首次构建卡在拉依赖 30 分钟，网络是唯一变量；写死镜像源后稳定在 4 分钟内。
2. **运行阶段用 `sh -c "exec java ..."` 而非直接 `java -jar`**。
   目的是让 java 成为容器 1 号进程，`docker stop` 发的 SIGTERM 能直达 JVM，触发 Spring 的优雅停机；
   中间夹一层 shell 而不加 `exec` 时，信号会被 shell 吞掉，容器只能等 10 秒超时后被 SIGKILL。

## 已知待办

- 当前运行中的 `lsp-api:v1` 构建于 `application.yml` 日志级别修正**之前**，容器内仍是 DEBUG 级 SQL 输出。
  重建镜像后需重新采集 `../02-compose/04-logs-backend.txt`，确认日志降为 INFO。
