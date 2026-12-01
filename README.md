# lecture-sign-platform · 讲座签到与反馈平台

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
| JDK | Temurin 17.0.13 |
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
| Node / npm | 20.18.1 / 10.8.2（见 `.nvmrc`） |
| Vue | 3.5.13 |
| Vite | 5.4.11 |
| Vue Router | 4.4.5 |
| Pinia | 2.2.6 |
| Axios | 1.7.9 |
| Element Plus | 2.8.8 |
| ECharts | 5.5.1 |

**基础设施**

`eclipse-temurin:17-jre-jammy`、`node:20.18.1-alpine`、`nginx:1.27.3-alpine`、`mysql:8.0.40`、Docker Compose v2.29、minikube v1.34.0、kubectl v1.30.2。
以上版本统一口径与常见坑详见 [`docs/team/env-baseline.md`](docs/team/env-baseline.md)。

---

## 3. 目录结构

```
lecture-sign-platform/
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

复制模板后按本机情况修改，**`.env` 不进仓库**：

```bash
cp .env.example .env
```

| 变量 | 默认值 | 说明 |
|---|---|---|
| `DB_HOST` | `127.0.0.1` | 本机直跑后端填 `127.0.0.1`；容器内跑填 `mysql` |
| `DB_PORT` | `3306` | MySQL 端口 |
| `DB_NAME` | `lecture-sign-platform` | 数据库名，全组统一。**名字含连字符，SQL 中引用必须加反引号** |
| `DB_USERNAME` | `g12` | 应用连接账号 |
| `DB_PASSWORD` | 假值 | 本机自行设置；仓库中禁止出现真实密码 |
| `DB_ROOT_PASSWORD` | 假值 | 仅 MySQL 容器首次初始化使用 |
| `SERVER_PORT` | `8080` | 后端监听端口 |
| `SPRING_PROFILES_ACTIVE` | `dev` | 环境标识 |
| `JWT_SECRET` | 假值 | 至少 32 位随机串，三人必须一致，否则 token 互不认 |
| `JWT_EXPIRE` | `7200` | token 有效期（秒） |
| `VITE_DEV_PORT` | `5173` | Vite dev server 端口 |
| `VITE_API_BASE_URL` | `/api` | 前端请求前缀，dev 下由 Vite proxy 转发 |
| `IMAGE_PREFIX` | `g12` | 镜像名前缀 |
| `WEB_PORT` | `80` | 前端宿主机映射端口 |
| `TZ` | `Asia/Shanghai` | 容器时区 |
| `K8S_NAMESPACE` | `enterprise-g12` | K8s 命名空间 |

> 后端 `application.yml` 全部采用 `${VAR:default}` 写法（如 `${DB_HOST:127.0.0.1}`），没有 `.env` 也能启动，避免第一天就抛 `Could not resolve placeholder`。

---

## 5. 本地启动

### 5.1 数据库

```bash
# 方式一：直接用 Docker 起一个 MySQL（MYSQL_DATABASE 会自动建库）
docker run -d --name g12-mysql \
  -p 3306:3306 \
  -e MYSQL_ROOT_PASSWORD=G12_root_pwd_2026 \
  -e MYSQL_DATABASE=lecture-sign-platform \
  -e MYSQL_USER=g12 \
  -e MYSQL_PASSWORD=G12_db_pwd_2026 \
  -e TZ=Asia/Shanghai \
  mysql:8.0.40

# 方式二：走 compose（推荐，和后端网络一致）
docker compose up -d mysql
```

> **库名含连字符 `-`，不是普通标识符**。MySQL 会把 `lecture-sign-platform` 当成 `lecture - sign - platform` 减法表达式解析，所以在 **SQL 文本里引用它时一律要加反引号**：
>
> ```sql
> CREATE DATABASE IF NOT EXISTS `lecture-sign-platform`
>   DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
> USE `lecture-sign-platform`;
> ```
>
> 不受影响的地方（不需要反引号）：JDBC URL、`.env` 里的 `DB_NAME`、`mysql` 命令行参数、`mysqldump` 参数、容器环境变量 `MYSQL_DATABASE`。
>
> **因此定一条硬规则：`database/schema.sql` 与 `database/seed.sql` 内部不写 `USE`、不写库名**，全部靠命令行 `mysql ... lecture-sign-platform < schema.sql` 指定。这样三个人的脚本永远不会因为少一个反引号而报错。

若用本机已装的 MySQL，先手工建库：

```bash
mysql -uroot -p -e "CREATE DATABASE IF NOT EXISTS \`lecture-sign-platform\` DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;"
mysql -uroot -p -e "CREATE USER IF NOT EXISTS 'g12'@'%' IDENTIFIED BY 'G12_db_pwd_2026'; GRANT ALL ON \`lecture-sign-platform\`.* TO 'g12'@'%'; FLUSH PRIVILEGES;"
```

初始化表结构与种子数据：

```bash
mysql -h127.0.0.1 -P3306 -ug12 -p lecture-sign-platform < database/schema.sql
mysql -h127.0.0.1 -P3306 -ug12 -p lecture-sign-platform < database/seed.sql
```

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

种子数据内置三种角色各一个（密码统一 `G12@2026`，仅用于本地与答辩演示）：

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
docker build -t g12-api:v1 ./backend         # 多阶段：maven:3.9.9-eclipse-temurin-17 → eclipse-temurin:17-jre-jammy
docker build -t g12-web:v1 ./frontend        # 多阶段：node:20.18.1-alpine → nginx:1.27.3-alpine

docker images | grep g12                    # 记录体积，存入 evidence/01-image
```

### 7.2 Compose

```bash
docker compose config                        # 先校验语法
docker compose up -d --build                 # 启动 mysql + backend + frontend
docker compose ps                            # 三服务应为 healthy / running
docker compose logs -f backend               # 排查启动问题
```

访问 `http://localhost:80`。重建 MySQL 容器后数据应仍在（依赖具名卷 `mysql-data`，已配置）。

### 7.3 Kubernetes

```bash
minikube start --cpus=2 --memory=4096
minikube addons enable ingress
minikube addons enable metrics-server

kubectl apply --dry-run=client -f k8s/       # 先 dry-run
kubectl apply -f k8s/

kubectl -n enterprise-g12 get pods,svc,ingress,pvc,hpa
kubectl -n enterprise-g12 get endpoints      # 必须非空，空了就是 F2 故障
```

镜像需先导入集群：

```bash
minikube image load g12-api:v1
minikube image load g12-web:v1
```

访问：`http://g12.course.local`（先在本机 hosts 加一条指向 `minikube ip` 的记录）。

### 7.4 发布与回滚（三人各自做一遍）

```bash
kubectl -n enterprise-g12 set image deploy/backend backend=g12-api:v2
kubectl -n enterprise-g12 rollout status deploy/backend
kubectl -n enterprise-g12 rollout history deploy/backend
kubectl -n enterprise-g12 rollout undo deploy/backend          # 回到上一版
kubectl -n enterprise-g12 rollout undo deploy/backend --to-revision=1
```

每人的命令、时间与输出存进 `evidence/05-release-rollback/`。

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
| 分页查询报 `ClassNotFoundException: net.sf.jsqlparser...` | MyBatis-Plus 被升到了 3.5.9+，退回 3.5.7 |
| 前端刷新非首页路由变 404 | Nginx 缺 `try_files $uri $uri/ /index.html;` |
| `docker compose` 报不认识 `healthcheck` | 用了 v1 的 `docker-compose`，改用 `docker compose`（v2） |
| 重建 MySQL 容器后数据全没了 | 没挂具名卷，检查 `compose.yaml` 的 `volumes: mysql-data:` |
| HPA 一直 `<unknown>` | metrics-server 没装或没就绪，`minikube addons enable metrics-server` 后等待 1–2 分钟 |
| `Endpoints` 为空 | Service 的 selector 与 Pod 标签不匹配（本组 F2 演练点），`kubectl get pod --show-labels` 对比 |
| 中文目录在 `git status` 里显示成 `\350\257...` | 执行 `git config --global core.quotepath false` |
