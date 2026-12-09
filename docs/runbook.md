# 运维操作手册（Runbook）

> 项目：lecture-sign-platform · 讲座签到与反馈平台
> 主笔：lqk。本手册覆盖本地启动、Compose 部署、K8s 部署、日常巡检、扩容与 HPA、发布与回滚。
> 标注「待 M4 实测」的命令步骤先按既定口径写出，实际输出、截图与时间待 Docker / 集群环境跑通后补入 `evidence/` 对应目录。

## 1. 环境前置与固定口径

| 项 | 固定值 | 备注 |
|---|---|---|
| 命名空间 | `lecture-sign-platform` | K8s 资源统一落在该命名空间 |
| 后端服务 | `lecture-sign-platform-backend`，容器内 `8080` | 不对外暴露，走 Service / Ingress |
| 前端服务 | `lecture-sign-platform-frontend`，容器内 `80` | 唯一对外暴露端口 |
| 数据库服务 | `lecture-sign-platform-mysql`，容器内 `3306` | 不对外暴露 |
| Ingress Host | `lecture-sign-platform.course.local` | 本机 hosts 指向 minikube IP |
| 后端镜像 | `lsp-api:v1` → `lsp-api:v2` | 禁止 `latest`；回滚用历史 revision |
| 前端镜像 | `lsp-web:v1` | 禁止 `latest` |
| HPA | `lecture-sign-platform-backend-hpa` | 副本 2 ~ 4，CPU 利用率 60% |

版本基线：JDK 17、Maven 3.9.9、Node 22.22.2 / npm 10.9.7、MySQL 8.0.40、Docker Compose v2、kubectl v1.30.2、minikube v1.34.0。详见 `docs/team/env-baseline.md`（组内材料，不进评分交付）。

## 2. 本地开发启动

### 2.1 数据库

本机 MySQL 建库与授权（库名混合大小写，四处写法一致）：

```sql
CREATE DATABASE IF NOT EXISTS LectureSignPlatform
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'lsp'@'%' IDENTIFIED BY 'change_me';
GRANT ALL ON LectureSignPlatform.* TO 'lsp'@'%';
FLUSH PRIVILEGES;
```

导入表结构与种子：

```bash
mysql -h127.0.0.1 -P3306 -ulsp -p LectureSignPlatform < database/schema.sql
mysql -h127.0.0.1 -P3306 -ulsp -p LectureSignPlatform < database/seed.sql
```

> 容器内实测（2026-12-09，MySQL 8.0.40 容器，空库一次执行）：总装导入 EXIT=0，七表行数
> `sys_role 3 / sys_user 10 / lecture 10 / registration 14 / status_log 28 / checkin_record 7 / feedback 2`，
> `sys_user.real_name` 的 HEX 为 `E7B3BB...`（UTF-8 正确，无双重编码）。
>
> 种子自洽性已于 2026-12-09 修正：原先 3001 / 3011 / 3012 有签到记录但报名单仍为 `REGISTERED`、
> 3010 链路过短，导致到场率算出 116.67%。现已保证「有签到必有对应状态」并补齐 3007/3010 的状态日志，
> 同时把 2002 改为容量 2 + 2 正式 + 1 候补（原先容量 3 却有 3 个候补、0 个正式报名，逻辑不成立）。
> 复核 SQL：`SELECT r.id, r.status FROM registration r JOIN checkin_record c ON c.registration_id=r.id
> WHERE r.status NOT IN ('CHECKED_IN','ATTENDED','EVALUATED');` 应返回空集。

### 2.2 后端

```bash
cd backend
./mvnw clean package -DskipTests
./mvnw spring-boot:run
```

健康检查：`GET http://127.0.0.1:8080/api/health`，期望 `data.database` 为 `UP`。
接口文档：`http://127.0.0.1:8080/api/doc.html`。

> 本机直跑时密码写在 `application-local.yml`（已 gitignore）；Spring Boot 不读根目录 `.env`。

> 本机实测（2026-12-07，JDK 17）：`mvnw compile` EXIT=0，后端起在 8080，`/api/health` 返回 `database: UP`。
> 只读域联调通过：`/stats/overview`（讲座 10 / 有效报名 6 / 签到 7 / 评价 2 / 均分 4.5）、`/stats/lectures/{id}`、
> `/stats/attendance-rate`、`/checkins`、`/feedbacks` 数值与库内 SQL 复核一致；未登录返回 `40003`，
> 时间范围非法返回 `32001`。签到 / 评价写链路待报名域状态推进端口就绪后接通（见 `docs/registration-port-lqk.md`）。
>
> 若本机工程路径含中文，`spring-boot:run` fork 子进程可能因 classpath 编码损坏报
> `ClassNotFoundException: com.lecturesignplatform.LectureSignPlatformApplication`：先 `mvnw clean compile`
> 确认产物落在 `target/classes/com/lecturesignplatform/`（而非扁平化到 `target/classes` 顶层）；仍失败时
> 绕过插件，`dependency:build-classpath` 导出依赖后用 `java -cp target/classes;<deps>` 直起，
> 读取导出的 classpath 文件须按 UTF-8 解码（用户名含中文，按 GBK 读会把路径读成乱码、依赖 jar 全部找不到）。

### 2.3 前端

```bash
cd frontend
npm ci
npm run dev      # http://localhost:5173，/api 由 Vite proxy 转发到后端
```

## 3. Docker Compose 部署

### 3.1 配置校验（先校验再起）

```bash
docker compose config
```

> VM 实测（2026-12-08，Docker Compose v5.5.1）：`docker compose config --quiet` 退出码 0，
> mysql 服务配置与变量替换正确；backend / frontend 在 full profile，默认不展开。
> 输出见 `evidence/02-compose/01-compose-config.txt`。

### 3.2 起服务

```bash
# 默认只起 mysql；backend / frontend 打了 full profile，需显式开启
docker compose up -d mysql
docker compose --profile full up -d --build
```

### 3.3 状态与日志核对

```bash
docker compose ps                          # 三服务应为 running / healthy
docker compose logs --timestamps backend
docker compose logs --timestamps frontend
docker compose logs --timestamps mysql
```

### 3.4 数据持久化验证（A2 验收点）

MySQL 数据挂在具名卷 `lecture-sign-platform-mysql-data`。删除并重建 MySQL 容器后，原有数据应仍在：

```bash
docker compose stop mysql && docker compose rm -f mysql
docker compose up -d mysql
# 重新连接后核对表与种子数据仍在
```

> VM 实测（2026-12-08，mysql:8.0.40）：停删 MySQL 容器（保留具名卷）后重建，
> 7 张表与种子数据完整保留，行数前后一致（sys_role3 / sys_user10 / lecture10 /
> registration12 / status_log15 / checkin_record7 / feedback2）。
> 输出见 `evidence/02-compose/05-volume-rebuild.txt`；其余 config / up / ps / logs 见 `evidence/02-compose/`。

## 4. Kubernetes 部署

### 4.1 启动集群与插件

```bash
minikube start --cpus=2 --memory=4096
minikube addons enable ingress
minikube addons enable metrics-server
```

> metrics-server 是 HPA 取 CPU 利用率的前提；启用后等待 1~2 分钟，`kubectl top pods` 能出指标再继续。
>
> VM 实测（2026-12-08，现成 Ubuntu 22.04 虚拟机）：节点 Ready v1.37.0，metrics-server v0.7.1
> 出指标，ingress-nginx-controller Running。minikube 内置模板按镜像 `@sha256` digest 锁定，
> 部分 digest 在国内镜像仓不存在会 ImagePullBackOff；处置为 `docker pull` 同 tag 版本镜像后
> `minikube image load` 导入节点、改 Deployment/Job 镜像为去 digest 的 tag 引用，细节见
> `evidence/00-环境前置状态-lqk.md` 2.4。既有 profile 内存沿用旧配置，`--memory=4096` 对
> 既有集群不生效，须删集群重建才能改内存。

### 4.2 导入镜像（镜像先载入集群）

```bash
minikube image load lsp-api:v1
minikube image load lsp-web:v1
```

### 4.3 校验与应用清单

文件名带序号前缀，apply 按字典序天然有序（namespace → configmap/secret → pv/pvc → mysql → backend → frontend → service → ingress → hpa）：

```bash
kubectl apply --dry-run=client -f k8s/
kubectl apply -f k8s/
```

### 4.4 资源核对

```bash
kubectl -n lecture-sign-platform get pods,svc,ingress,pvc,hpa
kubectl -n lecture-sign-platform get endpoints      # 必须非空；为空即 F2 服务路由故障
```

### 4.5 访问

本机 hosts 加一条指向 minikube IP：

```bash
minikube ip
# <minikube ip>  lecture-sign-platform.course.local
```

访问 `http://lecture-sign-platform.course.local`。

## 5. 日常巡检

| 检查项 | 命令 | 正常判据 |
|---|---|---|
| Pod 状态 | `kubectl -n lecture-sign-platform get pods` | 全 `Running`，无 `CrashLoopBackOff` / `ImagePullBackOff` |
| Service / Endpoints | `kubectl -n lecture-sign-platform get endpoints` | 后端、前端 Endpoints 非空 |
| Ingress | `kubectl -n lecture-sign-platform get ingress` | 地址已分配，Host 匹配 |
| HPA | `kubectl -n lecture-sign-platform get hpa` | 副本数在 min~max 之间，CPU 指标非 `<unknown>` |
| 日志 | `kubectl -n lecture-sign-platform logs <pod> --tail=100` | 无连续异常堆栈 |
| Events | `kubectl -n lecture-sign-platform get events --sort-by=.lastTimestamp` | 无反复 Warning / 失败调度 |

## 6. 扩容与 HPA

### 6.1 手动扩缩容

```bash
# 手动扩到 3 副本
kubectl -n lecture-sign-platform scale deploy/lecture-sign-platform-backend --replicas=3
# 缩回 2 副本
kubectl -n lecture-sign-platform scale deploy/lecture-sign-platform-backend --replicas=2
```

### 6.2 HPA 观察

```bash
kubectl -n lecture-sign-platform get hpa lecture-sign-platform-backend-hpa
kubectl -n lecture-sign-platform describe hpa lecture-sign-platform-backend-hpa
kubectl -n lecture-sign-platform top pods
```

HPA 依据 CPU 利用率在 2 ~ 4 副本间自动伸缩。压测脚本与 2→4 副本前后对比见 `evidence/06-hpa/`。

> 前提：目标 Deployment 容器必须声明 `resources.requests.cpu`，否则 HPA 利用率分母为空，指标一直 `<unknown>`。

## 7. 发布与回滚

### 7.1 滚动发布（v1 → v2）

```bash
kubectl -n lecture-sign-platform set image deploy/lecture-sign-platform-backend api=lsp-api:v2
kubectl -n lecture-sign-platform rollout status deploy/lecture-sign-platform-backend
kubectl -n lecture-sign-platform rollout history deploy/lecture-sign-platform-backend
```

### 7.2 异常发布验证（不存在的标签）

```bash
# 用不存在的标签触发 ImagePullBackOff，观察 Events 与探针表现
kubectl -n lecture-sign-platform set image deploy/lecture-sign-platform-backend api=lsp-api:v9
```

### 7.3 回滚

```bash
# 回到上一版
kubectl -n lecture-sign-platform rollout undo deploy/lecture-sign-platform-backend
# 回到指定 revision
kubectl -n lecture-sign-platform rollout undo deploy/lecture-sign-platform-backend --to-revision=1
```

> 每人一份发布/回滚记录（变更前/中/后命令、时间、输出）存 `evidence/05-release-rollback/`。

## 8. 常见故障与处置

| 现象 | 排查方向 | 处置 |
|---|---|---|
| `/api/health` 显示 `database: DOWN` | 密码仍是占位符，或 `lsp` 账号/库不存在 | 填 `application-local.yml` 真实密码；按 2.1 建号授权 |
| HPA 一直 `<unknown>` | metrics-server 未就绪，或 Deployment 缺 `requests.cpu` | `minikube addons enable metrics-server` 后等待；补 requests.cpu |
| Endpoints 为空 | Service selector 与 Pod 标签不一致（本组 F2 演练点） | `kubectl get pods --show-labels` 对比 Service selector |
| 前端刷新路由 404 | Nginx 缺 `try_files` | 检查前端容器 `nginx.conf` 的 `try_files $uri $uri/ /index.html;` |
| 后端 Pod `ImagePullBackOff` | 镜像标签不存在或未载入集群 | `minikube image load`；核对 tag 拼写，禁用 `latest` |
| 分页插件 `ClassNotFoundException: jsqlparser` | MyBatis-Plus 被升到 3.5.9+ | 退回 3.5.7 |
| 启动即 `ClassNotFoundException: LectureSignPlatformApplication` | 中文路径下 fork 子进程 classpath 编码损坏，或旧产物扁平化残留 | `mvnw clean compile` 核对 `target/classes/com/lecturesignplatform/` 包目录；必要时 `java -cp` 直起，classpath 文件按 UTF-8 解码 |

## 9. 巡检记录模板（待 M4 填实测）

| 时间 | 环境 | 检查项 | 观察结果 | 处置 | 记录人 |
|---|---|---|---|---|---|
| 待填 | 待填 | 待填 | 待填 | 待填 | lqk |
