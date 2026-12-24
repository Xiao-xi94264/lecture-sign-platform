# 运维操作手册（Runbook）

> 项目：g12 · 讲座签到与反馈平台
> 主笔：lqk。本手册覆盖本地启动、Compose 部署、K8s 部署、日常巡检、扩容与 HPA、发布与回滚。
> 标注「待 M4 实测」的命令步骤先按既定口径写出，实际输出、截图与时间待 Docker / 集群环境跑通后补入 `evidence/` 对应目录。

## 1. 环境前置与固定口径

| 项 | 固定值 | 备注 |
|---|---|---|
| 命名空间 | `g12` | K8s 资源统一落在该命名空间 |
| 后端服务 | `g12-backend`，容器内 `8080` | 不对外暴露，走 Service / Ingress |
| 前端服务 | `g12-frontend`，容器内 `80` | 唯一对外暴露端口 |
| 数据库服务 | `g12-mysql`，容器内 `3306` | 不对外暴露 |
| Ingress Host | `g12.course.local` | 本机 hosts 指向 `127.0.0.1`，经 NodePort 30080 访问 |
| 后端镜像 | `g12-api:v1` → `g12-api:v2` | 禁止 `latest`；回滚用历史 revision |
| 前端镜像 | `g12-web:v1` | 禁止 `latest` |
| HPA | `g12-backend-hpa` | 副本 2 ~ 4，CPU 利用率 60% |

版本基线：JDK 21（2026-12-18 由 17 升级，对齐课程要求）、Maven 3.9.9、Node 22.22.2 / npm 10.9.7、MySQL 8.0.40、Redis 7.4、Docker Compose v2、kubectl v1.30+、**minikube v1.34.0（driver=docker，单节点 `minikube`，Kubernetes v1.31.0）**。本机实测值见本文第 5 节与 `evidence/00-环境前置状态-lqk.md`。

## 2. 本地开发启动

### 2.1 数据库

本机 MySQL 建库与授权（库名混合大小写，四处写法一致）：

```sql
CREATE DATABASE IF NOT EXISTS ctts_g12
  DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'lsp'@'%' IDENTIFIED BY 'change_me';
GRANT ALL ON ctts_g12.* TO 'lsp'@'%';
FLUSH PRIVILEGES;
```

导入表结构与种子：

```bash
mysql -h127.0.0.1 -P3306 -ulsp -p ctts_g12 < database/schema.sql
mysql -h127.0.0.1 -P3306 -ulsp -p ctts_g12 < database/seed.sql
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

> 本机实测（2026-12-18，JDK 21.0.5）：`mvn package` EXIT=0，Spring Boot 3.3.5 起在 8080，`/api/health` 返回 `database: UP, redis: UP`；产物 class 文件 major version = 65（Java 21）。
> 只读域联调通过：`/stats/overview`（讲座 10 / 有效报名 6 / 签到 7 / 评价 2 / 均分 4.5）、`/stats/lectures/{id}`、
> `/stats/attendance-rate`、`/checkins`、`/feedbacks` 数值与库内 SQL 复核一致；未登录返回 `40003`，
> 时间范围非法返回 `32001`。签到 / 评价写链路待报名域状态推进端口就绪后接通（见 `docs/registration-port-lqk.md`）。
>
> 若本机工程路径含中文，`spring-boot:run` fork 子进程可能因 classpath 编码损坏报
> `ClassNotFoundException: com.lecturesignplatform.LectureSignPlatformApplication`：先 `mvnw clean compile`
> 确认产物落在 `target/classes/com/ctts_g12/`（而非扁平化到 `target/classes` 顶层）；仍失败时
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

MySQL 数据挂在具名卷 `g12-mysql-data`。删除并重建 MySQL 容器后，原有数据应仍在：

```bash
docker compose stop mysql && docker compose rm -f mysql
docker compose up -d mysql
# 重新连接后核对表与种子数据仍在
```

> **首次实测**（2026-12-08，mysql:8.0.40，7 张表阶段）：停删 MySQL 容器（保留具名卷）后重建，
> 表与种子数据完整保留，行数前后一致（sys_role3 / sys_user10 / lecture10 /
> registration12 / status_log15 / checkin_record7 / feedback2）。输出见 `evidence/02-compose/04-volume-persistence.txt`。
>
> **全量复验**（2026-12-10，12 张表阶段，含造数后的 132 万行）：`06-volume-rebuild-full.txt`，
> 重建前后**逐表行数完全一致**；binlog 六项参数、5 个触发器、`/api/categories` 6 条分类均未丢失。
> 这也是 A2 的硬验收点，答辩时优先给这份。

## 4. Kubernetes 部署

### 4.1 启动集群与插件

**实际使用环境是 minikube**（v1.34.0，driver=docker，单节点 `minikube`，Kubernetes v1.31.0；节点内运行时是 cri-dockerd + docker，不是 containerd）。

```bash
minikube start --kubernetes-version=v1.31.0     # driver=docker，与宿主共用 Docker 守护进程
kubectl config use-context minikube
kubectl get nodes          # 期望 minikube  Ready（v1.31.0，IP 192.168.49.2）
```

两个必需插件以项目内清单方式安装（**不用 `minikube addons enable`**：本机拉不到 `registry.k8s.io`，走项目内离线清单）：

```bash
kubectl apply -f k8s/addons/metrics-server.yaml     # 含 --kubelet-insecure-tls
kubectl apply -f k8s/addons/ingress-nginx.yaml      # Service 用 NodePort 30080/30443
kubectl -n kube-system   rollout status deploy/metrics-server
kubectl -n ingress-nginx rollout status deploy/ingress-nginx-controller
```

> metrics-server 是 HPA 取 CPU 利用率的前提；就绪后等 1~2 分钟，`kubectl top pods` 能出指标再继续。
>
> 清单已裁剪原版：去掉 admission webhook 与自定义 CRD，避免集群内 webhook 因证书不通阻塞启动。
> 若自定义清单报 `--disable-custom-resources` 未知参数，是因为该 flag 在 ingress-nginx v1.11.3 已移除，
> 本项目清单已不含此项。

### 4.2 导入镜像（镜像先载入节点）

**节点内的 docker 与宿主 `docker images` 不是同一份镜像库**：宿主有的镜像，集群里看不到，直接 apply 会 `ImagePullBackOff`。用 `minikube image load` 显式导入（本机运行时是 docker，`ctr -n k8s.io images import` 无效）：

```bash
for img in g12-api:v2 g12-web:v1; do
  minikube image load "$img"
done

# 核对
minikube image ls | grep g12
```

> 集群里镜像标签与宿主一致即可，前提是清单里的 `imagePullPolicy` 为 `IfNotPresent` 或 `Never`；
> 若写成 `Always`，kubelet 会去远端仓库拉，本地导入的镜像反而用不上。

### 4.3 校验与应用清单

文件名带序号前缀，apply 按字典序天然有序（namespace → configmap/secret → pv/pvc → mysql → backend → frontend → service → redis → ingress → hpa）。
> `14-redis-deploy.yaml` 排在 backend 之后，所以首次 apply 时后端会先报 `redis: DOWN`，等 Redis Pod Ready 后 Lettuce 自动重连（这就是降级设计），约 1 分钟内 `/api/health` 转 `UP`。

```bash
kubectl apply --dry-run=client -f k8s/
kubectl apply -f k8s/
```

### 4.4 资源核对

```bash
kubectl -n enterprise-g12 get pods,svc,ingress,pvc,hpa
kubectl -n enterprise-g12 get endpoints      # 必须非空；为空即 F2 服务路由故障
```

### 4.5 访问

Ingress 控制器以 NodePort 暴露（30080 → 80，30443 → 443），两条路径都可用：

```bash
# 路径一：走 NodePort，不需要改 hosts
curl -H "Host: g12.course.local" http://127.0.0.1:30080/

# 路径二：端口转发 + Host 头（本项目实测采用，证据 evidence/03-k8s-deploy/06-ingress-access.txt）
kubectl -n ingress-nginx port-forward svc/ingress-nginx-controller 8090:80
curl -H "Host: g12.course.local" http://127.0.0.1:8090/
```

浏览器访问需改 hosts（需要管理员权限），指向 `127.0.0.1`：

```
127.0.0.1   g12.course.local
```

> Ingress 的路由判定只看 HTTP 请求头里的 `Host`，因此 `-H "Host: ..."` 与改完 hosts 后的浏览器请求
> 在控制器看来完全等价；换到真实环境时只需把 hosts 或 DNS 指到 Ingress 对外地址，路由规则不用改。
> **不要**用 `minikube ip` —— 内置 K8s 没有该命令，节点就是本机。

## 5. 日常巡检

| 检查项 | 命令 | 正常判据 |
|---|---|---|
| Pod 状态 | `kubectl -n enterprise-g12 get pods` | 全 `Running`，无 `CrashLoopBackOff` / `ImagePullBackOff` |
| Service / Endpoints | `kubectl -n enterprise-g12 get endpoints` | 后端、前端 Endpoints 非空 |
| Ingress | `kubectl -n enterprise-g12 get ingress` | 地址已分配，Host 匹配 |
| HPA | `kubectl -n enterprise-g12 get hpa` | 副本数在 min~max 之间，CPU 指标非 `<unknown>` |
| 日志 | `kubectl -n enterprise-g12 logs <pod> --tail=100` | 无连续异常堆栈 |
| Events | `kubectl -n enterprise-g12 get events --sort-by=.lastTimestamp` | 无反复 Warning / 失败调度 |

## 6. 扩容与 HPA

### 6.1 手动扩缩容

```bash
# 手动扩到 3 副本
kubectl -n enterprise-g12 scale deploy/g12-backend --replicas=3
# 缩回 2 副本
kubectl -n enterprise-g12 scale deploy/g12-backend --replicas=2
```

### 6.2 HPA 观察

```bash
kubectl -n enterprise-g12 get hpa g12-backend-hpa
kubectl -n enterprise-g12 describe hpa g12-backend-hpa
kubectl -n enterprise-g12 top pods
```

HPA 依据 CPU 利用率在 2 ~ 4 副本间自动伸缩。压测脚本与 2→4 副本前后对比见 `evidence/06-hpa/`。

> 前提：目标 Deployment 容器必须声明 `resources.requests.cpu`，否则 HPA 利用率分母为空，指标一直 `<unknown>`。

## 7. 发布与回滚

### 7.1 滚动发布（v1 → v2）

```bash
kubectl -n enterprise-g12 set image deploy/g12-backend api=g12-api:v2
kubectl -n enterprise-g12 rollout status deploy/g12-backend
kubectl -n enterprise-g12 rollout history deploy/g12-backend
```

### 7.2 异常发布验证（不存在的标签）

```bash
# 用不存在的标签触发 ImagePullBackOff，观察 Events 与探针表现
kubectl -n enterprise-g12 set image deploy/g12-backend api=g12-api:v9
```

### 7.3 回滚

```bash
# 回到上一版
kubectl -n enterprise-g12 rollout undo deploy/g12-backend
# 回到指定 revision
kubectl -n enterprise-g12 rollout undo deploy/g12-backend --to-revision=1
```

> 每人一份发布/回滚记录（变更前/中/后命令、时间、输出）存 `evidence/05-release-rollback/`。

## 8. 常见故障与处置

| 现象 | 排查方向 | 处置 |
|---|---|---|
| `/api/health` 显示 `database: DOWN` | 密码仍是占位符，或 `lsp` 账号/库不存在 | 填 `application-local.yml` 真实密码；按 2.1 建号授权 |
| HPA 一直 `<unknown>` | metrics-server 未就绪，或 Deployment 缺 `requests.cpu` | 确认 `kubectl -n kube-system get pods` 里 metrics-server 为 Running（用 `k8s/addons/metrics-server.yaml`，含 `--kubelet-insecure-tls`）；补 requests.cpu |
| Endpoints 为空 | Service selector 与 Pod 标签不一致（本组 F2 演练点） | `kubectl get pods --show-labels` 对比 Service selector |
| 前端刷新路由 404 | Nginx 缺 `try_files` | 检查前端容器 `nginx.conf` 的 `try_files $uri $uri/ /index.html;` |
| 后端 Pod `ImagePullBackOff` | 镜像标签不存在或未载入节点（节点内 docker 与宿主镜像库不共享） | `minikube image load g12-api:v2`（前端同理）；核对 tag 拼写，禁用 `latest` |
| 分页插件 `ClassNotFoundException: jsqlparser` | MyBatis-Plus 被升到 3.5.9+ | 退回 3.5.7 |
| 启动即 `ClassNotFoundException: LectureSignPlatformApplication` | 中文路径下 fork 子进程 classpath 编码损坏，或旧产物扁平化残留 | `mvnw clean compile` 核对 `target/classes/com/lecturesignplatform/` 包目录；必要时 `java -cp` 直起，classpath 文件按 UTF-8 解码 |

## 9. 巡检记录模板（待 M4 填实测）

| 时间 | 环境 | 检查项 | 观察结果 | 处置 | 记录人 |
|---|---|---|---|---|---|
| 待填 | 待填 | 待填 | 待填 | 待填 | lqk |

---

## 5. 2026-12-18 实测环境补充（minikube）

> 本节是最终交付环境的实测结论；上文 4.1/4.2 已按 minikube 改写，本节补充 compose 端口、Ingress 访问等本机特有细节。

| 项 | 本机实测值 |
|---|---|
| 集群 | `minikube v1.34.0`，Kubernetes **v1.31.0**，driver=docker，单节点 `minikube`（IP `192.168.49.2`） |
| 容器运行时 | 节点内是 **cri-dockerd + docker**（不是 containerd），`ctr -n k8s.io images import` 无效 |
| 镜像进节点 | `docker save -o x.tar g12-api:v1 g12-web:v1` → `docker cp x.tar minikube:/var/tmp/` → `docker exec minikube docker load -i /var/tmp/x.tar` |
| Ingress 控制器 | `minikube addons enable ingress` 因访问不了 `registry.k8s.io` 超时；改用 `docker pull k8s.m.daocloud.io/ingress-nginx/controller:v1.11.2`（digest 与官方一致）后重打 tag 载入节点，并把控制器 Deployment 的 image 从 `...@sha256:...` 改成 `...:v1.11.2` 才吃到本地镜像 |
| Ingress 访问 | `curl -H 'Host: g12.course.local' http://192.168.49.2/...`；hosts 文件加 `192.168.49.2 g12.course.local`（需管理员） |
| metrics-server | 插件自带，`v1beta1.metrics.k8s.io` 为 True，`kubectl top` 可出数 |
| 压测方式 | 集群拉不到 busybox 等外部镜像，改用节点内 `curl` 并发：`docker exec -d minikube sh -c 'for i in $(seq 1 24); do ... curl ... & done; wait'` |
| compose 端口 | 本机 80 与 8081 被其他程序占用，用 `WEB_PORT=18080`：`docker compose --profile full up -d`，访问 `http://127.0.0.1:18080` |
| compose 库名 | 默认读未入库的 `.env`；要按 G12 约定建库时显式传 `DB_NAME=ctts_g12` |
| compose exec | 本机 Windows 下 `docker compose exec -T mysql ...` 会卡 stdin，用 `docker exec g12-mysql mysql ...` 等价替代 |

### 5.1 本机踩过的两个坑（答辩会问「你们路上遇到什么」）

1. **`ImagePullBackOff` 不一定是镜像写错**：`g12-api:v1` 明明存在，但 Pod 起不来 ——
   原因是镜像只在宿主 docker 里、不在 minikube 节点里。判据是 `describe pod` 的 Events
   显示 `Failed to pull image ... dial tcp ... i/o timeout`（网络不通），而不是 `manifest unknown`（标签错）。
2. **改了 Deployment 的 replicas 会与 HPA 抢字段**：`11-backend-deploy.yaml` 刻意不写 `replicas`，
   副本数由 HPA 独占；`kubectl scale` 后 HPA 会在下一个同步周期（≤30s）按指标把副本数拉回，属预期行为。
