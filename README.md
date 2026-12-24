# g12 · 讲座签到与反馈平台

## 1. 项目简介

面向校园讲座场景的签到与反馈平台，覆盖「讲座发布 → 学生报名 → 现场签到 → 听完确认 → 填写评价 → 统计导看」的完整链路。

**三种角色**

| 角色 | 能做什么 |
|---|---|
| 学生 | 浏览讲座、报名/取消、候补、签到、评价、看自己的记录 |
| 主办方（教师/社团） | 发布与编辑讲座、管理名额、核销签到码、查看本场统计 |
| 管理员 | 用户与角色管理、全站讲座与报名数据、全局统计 |

**核心业务流程**

```
讲座发布(草稿 → 已发布) 
   → 学生报名(名额够:已报名 / 名额满:候补)
   → 现场签到(已报名 → 已签到)
   → 听完确认(已签到 → 已听讲)
   → 填写评价(已听讲 → 已评价)
   → 归档(已评价 → 已归档)
异常分支：未签到自动取消、候补递补、讲座取消
```

状态流转只允许经由后端 `RegistrationStateMachine` 统一处理，并强制写入 `status_log`，禁止在业务代码里直接 `UPDATE registration SET status`。

---

## 2. 技术栈与版本（全组锁死，勿单独升级）

**后端**

| 组件 | 版本 |
|---|---|
| JDK | Temurin 21.0.5（`pom.xml` 的 `java.version=21`，2026-12-18 由 17 升级） |
| Maven | 3.9.9（仓库自带 `mvnw`，不必本机安装） |
| Spring Boot | 3.3.5 |
| MyBatis-Plus | 3.5.7（**不要升到 3.5.9+**，分页插件会 ClassNotFound） |
| MySQL | 8.0.40 |
| JWT | jjwt 0.11.5 |
| 接口文档 | Knife4j 4.5.0 |
| 密码加密 | spring-security-crypto（只引 crypto，不引 security starter） |

**前端**

| 组件 | 版本 |
|---|---|
| Node / npm | 22.22.2 / 10.9.7（`package.json` 的 `engines` 锁 `>=22.22.0 <23`、`>=10.9.0`） |
| Vue | 3.5.13 |
| Vite | 5.4.11 |
| Vue Router | 4.4.5 |
| Pinia | 2.2.6 |
| Axios | 1.7.9 |
| Element Plus | 2.8.8 |
| ECharts | 5.5.1 |

**基础设施**

`eclipse-temurin:21-jre-jammy`、`node:22.22.2-alpine`、`nginx:1.27.3-alpine`、`mysql:8.0.40`、`redis:7.4-alpine`、Docker Compose v2.29、**minikube v1.34.0（driver=docker，单节点 `minikube`，Kubernetes v1.31.0，节点内 cri-dockerd + docker）**、kubectl v1.30+、metrics-server v0.7.2、ingress-nginx v1.11.3。
以上版本统一口径见本节；本机实测环境（含 compose 端口、镜像进节点方式等差异）记录在 [`docs/runbook.md` 第 5 节](docs/runbook.md) 与 `evidence/00-环境前置状态-lqk.md`。

---

## 3. 目录结构

```
g12/
├── backend/                    Spring Boot 后端（含 Dockerfile、.dockerignore、mvnw）
├── frontend/                   Vue 3 前端（含 Dockerfile、nginx.conf、.dockerignore）
├── database/                   schema.sql、seed.sql 与按人分片的 modules/
├── k8s/                        namespace / configmap / secret.example / pv-pvc /
│                               mysql / backend / frontend / ingress / hpa
├── evidence/                   云原生过程证据
│   ├── 01-image/               镜像构建与体积
│   ├── 02-compose/             compose 启动与健康检查
│   ├── 03-k8s-deploy/          资源创建与 Pod 状态
│   ├── 04-logs-events/         日志与 Events
│   ├── 05-release-rollback/    发布与回滚（三人各一份）
│   ├── 06-hpa/                 HPA 压测扩缩容
│   └── 07-incident/            F2 故障工单
├── docs/                       交付文档（见第 8 节）
├── 课程设计报告/               三门课各一份 docx
├── compose.yaml
├── .env.example
└── README.md
```

---

## 4. 环境变量说明

**先搞清楚 `.env` 到底给谁用**——这一点最容易踩坑：

| 场景 | 配置方式 | 说明 |
|---|---|---|
| `docker compose up` | 根目录 `.env` | Compose 会自动读它做变量替换，**Spring Boot 本身不读 `.env`** |
| IDEA 里直接跑 Spring Boot | `application-local.yml` | 已配 `optional` 导入，放了就生效，该文件在 `.gitignore` 里 |
| K8s 部署 | ConfigMap + Secret | 真实密码放 Secret，见 `k8s/templates/02-secret.example.yaml` |

本地开发只需两步：复制 `.env`（给 compose 用）、复制 `application-local.yml`（给 IDEA 用）并填真实密码。

```bash
cp .env.example .env

cd backend/src/main/resources
cp application-local.yml.example application-local.yml
# 然后把 application-local.yml 里的 password 改成你本机 MySQL 里 lsp 账号的真实密码
```

| 变量 | 默认值 | 说明 |
|---|---|---|
| `DB_HOST` | `127.0.0.1` | 本机直跑后端填 `127.0.0.1`；容器内跑填 `mysql` |
| `DB_PORT` | `3306` | MySQL 端口 |
| `DB_NAME` | `ctts_g12` | 库名，按课程命名约定为 `ctts_<组号>`。**全组所有地方写法必须完全一致**（compose、ConfigMap、`.env`、application.yml） |
| `DB_USERNAME` | `lsp` | 应用连接账号 |
| `DB_PASSWORD` | `change_me` | 本机自行设置；**仓库内所有密码一律写 `change_me` 占位，真实值只放 `.env` 或 `application-local.yml`** |
| `DB_ROOT_PASSWORD` | `change_me_root` | 仅 MySQL 容器首次初始化使用 |
| `SERVER_PORT` | `8080` | 后端监听端口 |
| `SPRING_PROFILES_ACTIVE` | `dev` | 环境标识 |
| `JWT_SECRET` | 假值 | 至少 32 位随机串，三人必须一致，否则 token 互不认 |
| `JWT_EXPIRE` | `7200` | token 有效期（秒） |
| `VITE_DEV_PORT` | `5173` | Vite dev server 端口 |
| `VITE_API_BASE_URL` | `/api` | 前端请求前缀，dev 下由 Vite proxy 转发 |
| `IMAGE_PREFIX` | `g12` | 镜像名前缀（`g12-api:v1` / `g12-web:v1`） |
| `WEB_PORT` | `80` | 前端宿主机映射端口 |
| `TZ` | `Asia/Shanghai` | 容器时区 |
| `K8S_NAMESPACE` | `enterprise-g12` | K8s 命名空间（命名约定 `enterprise-<组号>`） |

> 后端 `application.yml` 全部采用 `${VAR:default}` 写法（如 `${DB_HOST:127.0.0.1}`），没有 `.env` 也能启动，避免第一天就抛 `Could not resolve placeholder`。

### 4.1 命名约定（本组 G12，验收会逐项核对）

| 对象 | 取值 | 落点 |
|---|---|---|
| Namespace | `enterprise-g12` | `k8s/00-namespace.yaml` |
| 镜像 | `g12-api:v1`、`g12-web:v1` | `compose.yaml`、`Dockerfile` 注释、README §7.1 |
| Service | `g12-frontend`、`g12-backend`、`g12-mysql` | `k8s/13-services.yaml`、`frontend/nginx.conf` 的反代地址 |
| 数据库 | `ctts_g12` | `compose.yaml`、`k8s/01-configmap.yaml`、`.env.example` |
| Ingress Host | `g12.course.local` | `k8s/20-ingress.yaml`（本机 hosts 解析） |
| 事件编号 | `INC-G12-001`（F2 服务路由故障，组号 12 ÷ 5 余 2） | `docs/incident-record.md` |

改任何一处都要四处同步：k8s 清单、compose、`.env.example`、文档与证据截图。**文档与证据里的 Namespace、Host、服务名必须与集群实际输出一致**，这是提交前自查的最后一条。

### 4.2 多环境配置方式

同一份构建产物，靠外部注入区分环境，镜像里不含任何环境差异：

| 环境 | 生效方式 | 数据源与密钥来源 |
|---|---|---|
| 本地开发 | `SPRING_PROFILES_ACTIVE` 不设，另放 `application-local.yml`（`optional` 导入，不入库） | 本机 MySQL / Redis，密码写在 `application-local.yml` |
| Docker Compose | compose 的 `environment:` 段 | `.env` → `${DB_*}`、`${JWT_*}` |
| Kubernetes | `ConfigMap`（非敏感）+ `Secret`（密码、JWT） | `k8s/templates/02-secret.example.yaml` 只提交示例，真实值 `kubectl create secret` 现场生成 |

优先级：命令行/环境变量 > `application-{profile}.yml` > `application.yml` 的 `${VAR:default}` 默认值。

---

## 5. 本地启动

### 5.1 数据库

```bash
# 方式一：直接用 Docker 起一个 MySQL（MYSQL_DATABASE 会自动建库）
docker run -d --name g12-mysql \
  -p 3306:3306 \
  -e MYSQL_ROOT_PASSWORD=change_me_root \
  -e MYSQL_DATABASE=ctts_g12 \
  -e MYSQL_USER=lsp \
  -e MYSQL_PASSWORD=change_me \
  -e TZ=Asia/Shanghai \
  mysql:8.0.40

# 方式二：走 compose（推荐，和后端网络一致）
docker compose up -d mysql
```

> **库名 `ctts_g12` 全部小写，按课程命名约定 `ctts_<组号>` 取**。仍要注意两点：
>
> - Windows 上的 MySQL 默认 `lower_case_table_names=1`，Linux 容器里的 MySQL 默认是 `0`（我们在 MySQL 的启动参数里显式写了 `--lower_case_table_names=0`）。库名、表名在容器里是**区分大小写**的，所以任何地方都照抄 `ctts_g12`，不要手改成 `CTTS_G12` 或 `Ctts_g12`。
> - 这个错误在 Windows 本机永远复现不出来，只会在容器或云上炸。所以定两条规矩：
>
> 1. **所有地方统一写 `ctts_g12`** —— `.env` 的 `DB_NAME`、`MYSQL_DATABASE`、K8s ConfigMap、JDBC URL 拼接，四处完全一致。
> 2. **`database/schema.sql` 与 `seed.sql` 内部不写 `USE`、不写库名**，一律由命令行 `mysql ... ctts_g12 < schema.sql` 指定。这样跨平台 `mysqldump` 恢复时，库名不会被 Windows 的规则改写成别的样子。
>
> 库名不含连字符，所以 SQL 里**不需要**反引号包裹。

若用本机已装的 MySQL，先手工建库与授权：

```bash
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS ctts_g12 DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
mysql -uroot -p -e "CREATE USER IF NOT EXISTS 'lsp'@'%' IDENTIFIED BY 'change_me'; GRANT ALL ON ctts_g12.* TO 'lsp'@'%'; FLUSH PRIVILEGES;"
```

初始化表结构与种子数据：

```bash
mysql -h127.0.0.1 -P3306 -ulsp -p ctts_g12 < database/schema.sql
mysql -h127.0.0.1 -P3306 -ulsp -p ctts_g12 < database/seed.sql
```

**空库自检（2026-12-18 实测，可复现）**：在一个全新的空库上按上面两条命令执行，`schema.sql` 与 `seed.sql` 均返回 0，建出 16 张表，各表行数如下——每张业务表都 ≥ 10 条（`sys_role` 是角色字典，业务上只有 3 种角色，3 条即全集）：

```text
sys_role 3        sys_user 12        lecture_category 10   lecture 10
registration 26   status_log 28      checkin_record 16     feedback 10
login_log 10      operation_log 10   notification 10       lecture_material 10
venue 25          venue_seat 3575    venue_route 15        password_reset_request 10
```

座位数据不是手写的，而是按每个场地自己的 `grid_rows × grid_cols` 用递归 CTE 生成（`database/seed/07_topup_min10.sql` 第 9 节），所以 25 个场地一共 3575 个座位，座位号 A1/A2/B1… 与场地网格严格对应，选座页面才能画出正确的行列。

> 如果你只是想跑通业务演示、不需要百万级数据，用 `schema.sql` + `seed.sql` 就够了；
> 需要压测/统计演示时再执行 `database/data-gen/bulk-100w.sql`（见 §5.1 末尾说明）。

### 5.2 后端

```bash
cd backend
./mvnw clean spring-boot:run          # Windows 用 mvnw.cmd
```

- 服务地址：`http://localhost:8080`
- 健康检查：`GET http://localhost:8080/api/health` → `{"code":0,...}`
- 接口文档（Knife4j）：`http://localhost:8080/doc.html`

### 5.3 前端

```bash
cd frontend
npm ci            # 首次；已有 node_modules 后改依赖才用 npm install
npm run dev       # http://localhost:5173
```

`vite.config.js` 已配置 `/api` 代理到 `http://localhost:8080`，前后端同时启动即可联调，无需额外配置跨域。

### 5.4 测试账号

种子数据内置三种角色各一个（密码统一 `LSP@2026`，仅用于本地与答辩演示）：

| 账号 | 角色 |
|---|---|
| `admin` | 管理员 |
| `teacher01` | 主办方 |
| `stu2024001` | 学生 |

---

## 6. 构建

```bash
# 后端可执行 jar
cd backend && ./mvnw clean package -DskipTests
# 产物：backend/target/*.jar

# 前端静态资源
cd frontend && npm ci && npm run build
# 产物：frontend/dist/
```

---

## 7. 容器与部署

### 7.1 镜像

```bash
docker build -t g12-api:v1 ./backend         # 多阶段：maven:3.9.9-eclipse-temurin-21 → eclipse-temurin:21-jre-jammy
docker build -t g12-web:v1 ./frontend        # 多阶段：node:22.22.2-alpine → nginx:1.27.3-alpine

docker images | grep g12   # 记录体积，存入 evidence/01-image
```

### 7.2 Compose

```bash
docker compose config --profile full         # 先校验语法
docker compose --profile full up -d --build  # 启动 mysql + redis + backend + frontend（后三者带 full profile，不加 --profile 不会起）
docker compose ps                            # 四服务应为 healthy / running
docker compose logs -f backend               # 排查启动问题
```

访问 `http://localhost:80`。重建 MySQL 容器后数据应仍在（依赖具名卷 `g12-mysql-data`，已配置）。

### 7.3 Kubernetes

本项目在 **minikube**（v1.34.0，driver=docker，单节点 `minikube`，Kubernetes v1.31.0）上实测；节点内是 cri-dockerd + docker，**不是** Docker Desktop 内置的 kind，所以 `docker exec desktop-control-plane ...` 这类命令在本机不存在。

```bash
# 1. 启动集群（driver 用 docker，与宿主共用 Docker 守护进程）
minikube start --kubernetes-version=v1.31.0
kubectl get nodes                             # 期望 minikube Ready

# 2. 插件以项目内清单安装
kubectl apply -f k8s/addons/metrics-server.yaml      # 含 --kubelet-insecure-tls
kubectl apply -f k8s/addons/ingress-nginx.yaml       # Service 用 NodePort 30080/30443

# 3. 应用业务清单
kubectl apply --dry-run=client -f k8s/        # 先 dry-run
kubectl apply -f k8s/

kubectl -n enterprise-g12 get pods,svc,ingress,pvc,hpa
kubectl -n enterprise-g12 get endpoints   # 必须非空，空了就是 F2 故障
```

镜像需先进节点——节点内的 docker 与宿主 `docker images` 不是同一份镜像库：

```bash
for img in g12-api:v2 g12-web:v1; do
  minikube image load "$img"
done
minikube image ls | grep g12                 # 核对：g12-api:v1 / v2、g12-web:v1
```

访问：`http://g12.course.local`，两种方式——NodePort 直连（`127.0.0.1:30080`），
或 `kubectl -n ingress-nginx port-forward svc/ingress-nginx-controller 8090:80` 后访问 `127.0.0.1:8090`。
浏览器方式需在 hosts 加 `127.0.0.1  g12.course.local`；命令行可用
`curl -H "Host: g12.course.local" http://127.0.0.1:30080/` 免改 hosts。

### 7.4 发布与回滚（三人各自做一遍）

```bash
# Deployment 全名 g12-backend，容器名 api
kubectl -n enterprise-g12 set image deploy/g12-backend api=g12-api:v2
kubectl -n enterprise-g12 rollout status deploy/g12-backend
kubectl -n enterprise-g12 rollout history deploy/g12-backend
kubectl -n enterprise-g12 rollout undo deploy/g12-backend            # 回到上一版
kubectl -n enterprise-g12 rollout undo deploy/g12-backend --to-revision=1
```

每人的命令、时间与输出存进 `evidence/05-release-rollback/<姓名>/`。

### 7.5 故障演练（本组 F2）

把 Service 的 `selector.app` 改成与 Pod 标签不一致，`Endpoints` 变空、页面 502。排查与恢复全过程记入 `docs/incident-record.md`，编号 `INC-G12-001`。

---

## 8. 文档索引

| 文件 | 内容 |
|---|---|
| [`docs/requirements.md`](docs/requirements.md) | 角色、功能清单、状态流转图 |
| [`docs/database-design.md`](docs/database-design.md) | ER 图、表结构、索引说明 |
| [`docs/frontend-design.md`](docs/frontend-design.md) | 组件划分图、store 设计、接口调用约定 |
| [`docs/api-doc/`](docs/api-doc/) | 接口文档导出（Knife4j / Apifox） |
| [`docs/api-test/`](docs/api-test/) | Apifox 测试集合与运行结果 |
| [`docs/business-flow-record.md`](docs/business-flow-record.md) | 主流程、异常流程、统计的页面操作记录与截图 |
| [`docs/runbook.md`](docs/runbook.md) | 部署、巡检、回滚操作手册 |
| [`docs/operation-record.md`](docs/operation-record.md) | 日常运维操作记录 |
| [`docs/incident-record.md`](docs/incident-record.md) | 故障工单 `INC-G12-001` |
| [`docs/contribution-table.md`](docs/contribution-table.md) | 三人贡献表 |
| [`docs/ai-usage-statement.md`](docs/ai-usage-statement.md) | AI 使用声明 |
| [`docs/team/`](docs/team/) | 组内协作材料：分工、环境基线、进度看板、建仓流程 |

---

## 9. 协作约定

- 分支：`main` 受保护，禁止直接 push；功能开发走 `feat/<域>-<功能>`，修 bug 走 `fix/<域>-<问题>`。
- PR 必须由**另一位同学** review 通过才能合并；合并用 `--no-ff`，**禁止 squash**（会抹平个人提交记录，影响贡献分核算）。
- 每人每天至少 push 一次，不要把提交堆到截止日前。
- 共享文件（`Result`、全局异常、`request.js`、`router/index.js`、`database/schema.sql`、`compose.yaml`）由单一 owner 修改，其他人只提 comment。
- `database/schema.sql` 由 `database/modules/` 下三份分片拼接生成，各人只改自己那份。
- 提交前确认：`git status` 里没有 `.env`、`node_modules/`、`target/`、`*.log`、IDE 配置。

---

## 10. 常见问题

| 现象 | 原因与处理 |
|---|---|
| 启动报 `Could not resolve placeholder 'DB_HOST'` | `application.yml` 少了默认值，改成 `${DB_HOST:127.0.0.1}` |
| `/api/health` 返回 `database: DOWN`，日志为 `Access denied for user 'lsp'@'localhost'` | 密码还是占位符 `change_me`，或 `lsp` 账号不存在。复制 `application-local.yml.example` 为 `application-local.yml` 并填入真实密码；账号不存在则按 5.1 节建号授权 |
| 分页查询报 `ClassNotFoundException: net.sf.jsqlparser...` | MyBatis-Plus 被升到了 3.5.9+，退回 3.5.7 |
| 前端刷新非首页路由变 404 | Nginx 缺 `try_files $uri $uri/ /index.html;` |
| `docker compose` 报不认识 `healthcheck` | 用了 v1 的 `docker-compose`，改用 `docker compose`（v2） |
| 重建 MySQL 容器后数据全没了 | 没挂具名卷，检查 `compose.yaml` 的 `name: g12-mysql-data` |
| HPA 一直 `<unknown>` | metrics-server 没装或没就绪。本项目清单 `k8s/addons/metrics-server.yaml` 已带 `--kubelet-insecure-tls`，apply 后等 1–2 分钟再 `kubectl top pods` |
| `Endpoints` 为空 | Service 的 selector 与 Pod 标签不匹配（本组 F2 演练点），`kubectl get pod --show-labels` 对比 |
| 中文目录在 `git status` 里显示成 `\350\257...` | 执行 `git config --global core.quotepath false` |

---

## 交付状态（2026-12-18 本轮实测，可作为答辩索引）

| 验收项 | 现状 | 证据 |
|---|---|---|
| 镜像多阶段 + 版本标签 | 宿主 `docker images`：`g12-api:v1` 602MB、`g12-web:v1` 75.7MB（minikube 节点内为 390MB / 49.7MB），maven:21→JRE21、node→nginx，无 latest，Dockerfile 内无密码 | `evidence/01-image/01-images-list.txt` |
| compose 四服务 | mysql / redis / backend / frontend 全 healthy，**只发布前端端口**（本机用 18080） | `evidence/02-compose/01~04` |
| compose 数据持久化 | 删 MySQL 容器重建后标记行与 3575 个座位不变 | `evidence/02-compose/04-volume-persistence.txt` |
| K8s 必交资源 | dry-run 通过；PVC `Bound`、四个 Service `Endpoints` 非空、Ingress 200、HPA 生效；`/api/health` 四项全 `UP`（database、redis 均通） | `evidence/03-k8s-deploy/01~11` |
| 空库可复现 | 新库灌 `schema.sql` + `seed.sql`：16 张表建齐并灌入种子数据（venue_seat 3575 行） | `README.md` §5.1 |
| 日志与 Events | 四类输出齐全，`--previous` 无历史的原因如实写明 | `evidence/04-logs-events/01~08` |
| 发布与回滚 | v1→v2 成功；v9 异常发布 `ImagePullBackOff` 且业务未中断；`rollout undo` 恢复 | `evidence/05-release-rollback/g12/` |
| HPA | 24 路并发 → 利用率 100%/60% → 副本 2→3（desired 4）→ 回缩 | `evidence/06-hpa/01-hpa-lifecycle.txt` |
| F2 故障演练 | INC-G12-001：selector 打错 → Endpoints `<none>` → 503；patch 回 → 200 | `evidence/07-incident/g12/`、`docs/incident-record.md` |
| 命名一致性 | Namespace `enterprise-g12`、服务 `g12-*`、库 `ctts_g12`、Host `g12.course.local`、镜像 `g12-*:v1` | `README.md` §4.1 |

> 环境：minikube v1.34.0 / Kubernetes v1.31.0（docker driver），实测命令与踩坑见 `docs/runbook.md` 第 5 节。
