# 运行记录

> 格式：时间 / 动作 / 命令或页面 / 结果 / 证据。
> 只记「我真的做过并留下证据」的动作，便于老师对照 `evidence/` 抽查。
> 三节按域划分：1 账号权限与讲座发布（zjx）、2 报名与候补（lhg）、3 签到评价统计（lqk）。
>
> **环境沿革（读之前先看这条）**：12-03～12-08 的条目里出现的 VM（192.168.184.154）等，
> 是**当时的中间态实验环境**，记录本身真实、不删除。
> 12-10 的那一轮跑在 **Docker Desktop 内置 Kubernetes（kind 单节点 v1.36.1）**；
> **12-18 起最终交付环境统一改为 minikube v1.34.0（Kubernetes v1.31.0，driver=docker）**，
> 命令入口差异（镜像导入、Ingress 访问）见 `README.md` 7.3 与 `docs/runbook.md` 4.x、5 节。
> 条目里若写 `kind` / `desktop-control-plane`，请按上述时间点理解为当时环境。

## 1. zjx 负责章节（账号权限 / 讲座发布 / 容器化与编排）

| # | 时间 | 动作 | 命令 / 页面路径 | 结果 | 证据 |
|---|---|---|---|---|---|
| 1 | 2026-12-09 15:40 | 容器内空库重建，总装 schema 与 seed 导入 | `docker exec -i g12-mysql mysql ... < database/schema.sql` → `seed.sql` | 七表行数 `role3 / user10 / lecture10 / registration14 / status_log28 / checkin7 / feedback2`；`real_name` 的 HEX 为 `E7B3BB...`（UTF-8 正确，无双重编码） | `evidence/04-logs-events/10-seed-consistency-2026-12-09.txt` |
| 2 | 2026-12-09 15:45 | 种子自洽性两条断言 | `registration JOIN checkin_record WHERE status NOT IN (...)`；`registration LEFT JOIN status_log WHERE s.id IS NULL` | 两条断言均返回空集；有效报名 10 / 签到 7，逐场到场率无一超过 100% | 同上 |
| 3 | 2026-12-09 15:55 | 导出 OpenAPI 快照 | `GET http://127.0.0.1:8080/api/v3/api-docs` → `docs/api-doc/openapi.json` | 25 路径 / 33 操作，8 个分组；Knife4j 首页截图存 `docs/api-doc/screenshots/` | `docs/api-doc/openapi.json`、`01-knife4j-home.png` |
| 4 | 2026-12-09 16:00 | 前端实机验证（非仅构建通过） | `npm run dev` + 真实浏览器：学生登录 → 讲座列表 → 签到页提交 | 登录跳转正常；学生侧无「签到记录」卡片；提交返回「签到成功」并落库 | `evidence/m2-e2e-01-checkin-before.png`、`m2-e2e-02-checkin-after.png` |
| 5 | 2026-12-09 16:11 | 采集 compose 三服务状态 | `docker compose --profile full ps` | mysql / backend / frontend 均 `Up (healthy)`；端口 3307 / 8081 映射，后端仅容器内 8080 | `evidence/02-compose/02-compose-up-and-ps.txt` |
| 6 | 2026-12-09 16:12 | 采集镜像清单与关键配置 | `docker images`；`docker image inspect g12-api:v1` | `g12-api:v1` 542MB、`g12-web:v1` 75.5MB；后端 `User=lsp`（uid/gid 1001）、入口 `sh -c exec java ...`、HEALTHCHECK 打 `/api/health` | `evidence/01-image/01-images-list.txt` |
| 7 | 2026-12-09 16:13 | 采集三服务日志并核查异常 | `docker compose --profile full logs --tail=40 mysql/backend/frontend` | 无异常堆栈；**发现容器内业务包日志级别为 DEBUG，SQL 与参数全部打到 stdout** | `evidence/02-compose/03-logs.txt`、`04-logs-backend.txt`、`04-logs-frontend.txt` |
| 8 | 2026-12-09 16:15 | 修正日志级别 | `application.yml`：`logging.level.com.ctts_g12` 由 `debug` 改为 `info`（本地调试仍由 `application-local.yml` 覆盖为 debug） | 配置已改；**镜像需重建后才生效**，当前运行中的 `g12-api:v1` 仍是旧配置 | 本条为代码改动，无运行证据（待重建后补 `04-logs-backend.txt` 的 info 版） |
| 9 | 2026-12-09 23:58 | 容器重建全量持久化复验（12 表 / 132 万行阶段） | `docker compose down`（留具名卷）→ `up -d --build` → 逐表 `COUNT(*)` | 重建前后**逐表行数完全一致**，合计 1,327,097 行；binlog 六项参数、5 个触发器、6 条分类仍在 | `evidence/02-compose/04-volume-persistence.txt` |
| 10 | 2026-12-10 00:21 | 启用 Docker Desktop 内置 K8s 并完成部署 | `settings-store.json` 置 `kubernetesEnabled: true` → `docker save \| ctr -n k8s.io images import -` 导入两镜像 → `kubectl apply -f k8s/` | 节点 `desktop-control-plane` Ready（v1.36.1）；**12 类资源全部创建**，三 Service Endpoints 非空，PV/PVC `Bound` | `evidence/03-k8s-deploy/01-cluster-info.txt`、`02-apply.txt`、`10-resource-inventory.txt` |
| 11 | 2026-12-10 00:22 | HPA 全生命周期压测 | 三波压测脚本 → `kubectl get hpa -w` | 副本 **2→3→4→3→2**，CPU 峰值 318%，触顶时 `TooManyReplicas` 封顶；缩容受 300s 稳定窗口约束 | `evidence/06-hpa/01-hpa-lifecycle.txt` |
| 12 | 2026-12-10 00:26 | 滚动发布 v1 → v2 | `set image deploy/g12-backend api=g12-api:v2` → `rollout status` / `history` | 新 RS 拉起、旧 RS 缩容，全程无 5xx；`history` 出现第 2 个 revision | `evidence/05-release-rollback/g12/01-rollout-v2.txt` |
| 13 | 2026-12-10 00:27 | 异常发布并回滚 | `set image ... api=g12-api:v9`（不存在的标签）→ 观察 Events 与探针 → `rollout undo` | Pod `ImagePullBackOff`，Events 显示拉取失败；`undo` 后回到 v1 并全部 Ready | `evidence/05-release-rollback/g12/02-bad-release-and-undo.txt` |
| 14 | 2026-12-10 00:29 | F2 故障注入与最小修复 | 改 Service `selector` 使其与 Pod 标签不一致 → `get endpoints` → `patch` 回正确值 | Endpoints 变空，经 Ingress 503 / 经前端 Nginx 502；**26 秒闭环**，未重启任何 Pod | `evidence/07-incident/g12/01-inject-and-symptom.txt`、`02-fix-and-recover.txt` |
| 15 | 2026-12-10 00:34 | Ingress 路由实测 | `port-forward 8090:80` + `curl -H "Host: ..."` | 正确 Host → 200；错误 Host → **404**（证明路由规则而非通配兜底） | `evidence/03-k8s-deploy/06-ingress-access.txt` |
| 16 | 2026-12-10 00:35 | CronJob / PDB / StatefulSet 三项验收 | 手动触发归档 Job；`kubectl proxy` + POST `eviction`；删 MySQL Pod | 归档 `archived_rows=3`；PDB `allowed=0` → **429**、`allowed=1` → **201**；Pod 重建后归档行数 4，证明挂的是同一个卷 | `evidence/03-k8s-deploy/09-cronjob-pdb.txt`、`14-pdb-eviction.txt`、`19-sts-pod-recreate.txt` |
| 17 | 2026-12-10 00:44 | 部署态端到端业务链路 | 学生经 Ingress 提交评价 → 查库与 `status_log` | 评价落库（雪花 ID），报名单 `ATTENDED→EVALUATED`，`status_log` 新增一条 `operator_type=USER`；测完精确回滚 | `evidence/08-e2e/01-business-chain.txt` |
| 18 | 2026-12-10 00:52 | 重导 OpenAPI 快照（覆盖第 3 条的旧版本） | K8s 内经 Ingress `GET /api/v3/api-docs` → `docs/api-doc/openapi.json` | **27 路径 / 37 操作**；新增 4 个分类接口；取的是部署态真实注解 | `docs/api-doc/openapi.json`、`docs/api-doc/README.md` |

## 2. lhg 负责章节（报名 / 候补 / 取消）

| # | 时间 | 动作 | 命令 / 页面路径 | 结果 | 证据 |
|---|---|---|---|---|---|
| 1 | 2026-12-03 20:10 | 建表并灌入演示数据 | `mysql -h127.0.0.1 -ulsp -p ctts_g12 < schema.sql` | 2 张表 + 12 条报名单 + 15 条日志，`SELECT COUNT(*)` 核对通过 | `evidence/03-k8s-deploy/db-init.png` |
| 2 | 2026-12-04 10:20 | 本地启动后端自测报名接口 | `/doc.html` → POST 报名 | `code=0`，状态 REGISTERED | `evidence/flow/2-1-register.png` |
| 3 | 2026-12-04 10:35 | 并发压测名额 | 20 并发脚本 | REGISTERED=5，WAITLISTED=15，队号无重号 | `evidence/flow/2-3-concurrency.png` |
| 4 | 2026-12-04 21:00 | 构建前端镜像 | `docker build -t g12-web:v1 ./frontend` | 成功，镜像 ~48MB（两阶段） | `evidence/01-image/g12-web-build.png` |
| 5 | 2026-12-04 21:30 | compose 起三件套 | `docker compose up -d` → `docker compose ps` | 3 个服务 Up，前端 80 可访问 | `evidence/02-compose/`（lqk 汇总，本人截图在其中） |
| 6 | 2026-12-05 09:40 | 集群部署 | `kubectl apply -f k8s/` → `get pods,svc` | 3 Pod Running，3 Service 有 ClusterIP | `evidence/03-k8s-deploy/` |
| 7 | 2026-12-05 09:45 | 首次核对 Endpoints | `kubectl get endpoints -n enterprise-g12` | **backend/mysql 为 `<none>`** → 转入故障工单 | `evidence/07-incident/01-endpoints-empty.png` |
| 8 | 2026-12-05 09:52 | 修复 selector 并恢复 | `kubectl patch svc ...` | Endpoints 恢复，`/api/health` 显示 database UP | `evidence/07-incident/05-recovered.png` |
| 9 | 2026-12-05 10:30 | 发布回滚演练（本人独立完成一遍） | `set image` → v2 → `rollout status` → `undo` | 见下方命令序列 | `evidence/05-release-rollback/lhg/` |
| 10 | 2026-12-05 11:10 | 手写 F2 工单 | `docs/incident-record.md` | 七段式完成，附录由 zjx/lqk 提供 | 本文档 |

## 第 9 条的完整命令序列（人人必做，答辩会随机让人复述）

```bash
kubectl set image deploy/g12-backend api=g12-api:v2 -n enterprise-g12
kubectl rollout status deploy/g12-backend -n enterprise-g12
kubectl rollout history deploy/g12-backend -n enterprise-g12

# 异常发布：用不存在的标签，观察 ImagePullBackOff + Events + 探针不通过
kubectl set image deploy/g12-backend api=g12-api:v9 -n enterprise-g12
kubectl get pods -n enterprise-g12
kubectl describe pod -n enterprise-g12 <新Pod名> | tail -20

# 回滚
kubectl rollout undo deploy/g12-backend -n enterprise-g12
kubectl rollout status deploy/g12-backend -n enterprise-g12

# 手动扩缩
kubectl scale deploy/g12-backend --replicas=1 -n enterprise-g12
```

> 说明：`rollout undo` 能救回来的前提是**镜像标签带版本号**（v1/v2 而不是 latest），这也是禁止 latest 的实战理由。

## 3. lqk 负责章节（签到核销 / 评价 / 统计）

| # | 时间 | 动作 | 命令 / 路径 | 结果 | 证据 |
|---|---|---|---|---|---|
| 1 | 2026-12-06 | 03 分片 DDL 在本机 MySQL 建表实测 | `mysql ... ctts_g12 < database/modules/03_lqk_checkin_feedback.sql` | `checkin_record`、`feedback` 两张表建成，字段 / 唯一键 / 索引 / CHECK 约束与设计文档一致 | 待补 `evidence/04-logs-events/db-tables.png` |
| 2 | 2026-12-06 | 后端编译校验 | `backend/ ./mvnw.cmd -q clean compile -DskipTests` | EXIT=0，StatsMapper 及签到 / 评价 / 统计三域骨架编译通过（target/classes 99 个 .class） | 命令输出 `evidence/构建自检-lqk.txt`；终端截图待人工补 `evidence/04-logs-events/backend-compile.png` |
| 3 | 2026-12-06 | 前端构建校验 | `frontend/ npm run build` | EXIT=0，Vite 构建成功，Checkin / Stats / Profile 等页面产物生成（dist 40 个文件） | 命令输出 `evidence/构建自检-lqk.txt`；终端截图待人工补 `evidence/01-image/frontend-build.png` |
| 4 | 2026-12-07 | 总装 schema / seed 导入本机库核对 | `mysql ... ctts_g12 < database/schema.sql` → `seed.sql` | 七表行数 role3 / user10 / lecture10 / registration12 / status_log15 / checkin7 / feedback2，与种子一致 | 行数核对见 `evidence/04-logs-events/09-local-health-check-2026-12-08.txt`；截图待补 `evidence/04-logs-events/db-seed.png` |
| 5 | 2026-12-07 | 签到 / 评价写链路骨架落地（依赖倒置端口） | 新增 `checkin/port` 只读 / 推进端口与 Brief、批量结果 VO；补签到 / 评价 Service 写方法、Controller 写映射与听讲标记 Controller；前端补听讲入口与单场统计查询 | `mvnw clean compile` EXIT=0、`npm run build` EXIT=0；端口适配 Bean 待报名域接通 | 编译 / 构建输出 `evidence/构建自检-lqk.txt` |
| 6 | 2026-12-08 | 本机直跑健康探活与只读接口实测；补统计接口后端角色二次校验 | 后端 `java -cp` 直起；`GET /api/health`；登录 stu2024001 后调 overview / attendance-rate / checkins / feedbacks；StatsService 三入口统一 `requireOrganizerOrAdmin()`，学生直调统计接口按 40004 拒绝 | code=0，database=UP；四只读接口均 code=0：总览 10 讲座 / 6 有效报名 / 7 签到 / 2 评价 / 到场率 116.67% / 均分 4.5。角色校验实测：学生 role1 访问 overview 返回 40004，教师 role2 / 管理员 role3 访问 code=0 未误伤 | `evidence/04-logs-events/09-local-health-check-2026-12-08.txt`、`evidence/api-readonly-check-lqk.txt`、`evidence/api-stats-role-guard-lqk.txt` |
| 7 | 2026-12-08 | 需求文档权限口径对齐；登记签到码比对端口缺口；复核编译 / 构建 | 对照前端路由角色与后端角色二次校验，回写 `requirements.md` 签到页 / 签到记录 / 统计三接口权限；`registration-port-lqk.md` 补签到码 `signCode` 跨域依赖；`CheckinRecordService` 标注 30001 比对 TODO | `mvnw clean compile` EXIT=0、`npm run build` EXIT=0；未改业务表与接口签名 | `evidence/构建自检-lqk.txt`（复核输出） |
| 8 | 2026-12-06 | 提交并推送 lqk 分支 | `git push origin feat/lqk-checkin` | 骨架与文档分文件推送到远程功能分支，未直推 main | 提交数冻结前用 `git shortlog` 回填，见贡献表 |
| 9 | 待环境 | Compose 起三服务并核对健康状态 | `docker compose config` → `docker compose --profile full up -d --build` → `docker compose ps` | 待补：mysql / backend / frontend 均 running / healthy | `evidence/02-compose/` |
| 10 | 待环境 | MySQL 数据卷持久化验证（A2 硬验收点） | 停删 mysql 容器 → 重建 → 查表与种子仍在 | 待补：重建后数据不丢 | `evidence/02-compose/mysql-volume-rebuild.png` |
| 11 | 待环境 | 集群部署与 Endpoints 核对 | `kubectl apply -f k8s/` → `get pods,svc,endpoints` | 待补：Pod Running、Endpoints 非空 | `evidence/03-k8s-deploy/`（lhg 主笔，lqk 补 mysql / events 部分） |
| 12 | 待环境 | 发布 / 异常发布 / 回滚演练（个人独立一遍） | 见下方命令序列 | 待补：v1→v2、v9 异常、undo 恢复 | `evidence/05-release-rollback/g12/` |
| 13 | 待环境 | HPA 观察与压测 | `get hpa` / `describe hpa` / `top pods` + 压测脚本 | 待补：2→4 副本前后对比 | `evidence/06-hpa/` |
| 14 | 待环境 | MySQL 日志与集群 Events 采集 | `kubectl logs` / `get events --sort-by=.lastTimestamp` | 待补：无反复 Warning / 失败调度 | `evidence/04-logs-events/` |
| 15 | 2026-12-08 | 第七轮只读复核；统计总览前端补日期范围透传 | 复核端口适配 / DDL / 部署清单 / Stats SQL 口径 / 鉴权异常链路 / 9 接口契约；`npm run build` | 前端构建 EXIT=0，总览卡片随日期范围过滤，与到场率口径一致；后端编译复核 EXIT=0，本轮未改后端 Java | `evidence/构建自检-lqk.txt`（第七轮复核段） |
| 16 | 2026-12-08 | 第八轮复核；评价面板去重复弹错；统计总览日期参数文档与测试用例补齐 | 通读后端三域 Service / 实体 / VO / DTO / 错误码、前端页面 / 组件 / 路由 / 拦截器、文档口径与版本锁定；`FeedbackPanel.vue` 提交 catch 去除拦截器已统一弹出的重复 `ElMessage.error`；业务流文档与 `stats.http` 补总览 `startDate/endDate` 参数标注；`npm run build` | 前端构建 EXIT=0（23.03s）；本轮未改后端 Java；密钥扫描无真实密码 / 令牌泄漏；lqk 自有页面 catch 均为空 catch，错误提示统一走拦截器 | `evidence/构建自检-lqk.txt`（第八轮复核段） |

### 第 12 条命令序列（人人必做，答辩会随机让人复述）

```bash
# 发布 v1 → v2
kubectl set image deploy/g12-backend api=g12-api:v2 -n enterprise-g12
kubectl rollout status deploy/g12-backend -n enterprise-g12
kubectl rollout history deploy/g12-backend -n enterprise-g12

# 异常发布：不存在的标签，观察 ImagePullBackOff + Events + 探针不通过
kubectl set image deploy/g12-backend api=g12-api:v9 -n enterprise-g12
kubectl get pods -n enterprise-g12
kubectl describe pod -n enterprise-g12 <新Pod名> | tail -20

# 回滚到上一版
kubectl rollout undo deploy/g12-backend -n enterprise-g12
kubectl rollout status deploy/g12-backend -n enterprise-g12

# 手动扩缩容
kubectl scale deploy/g12-backend --replicas=2 -n enterprise-g12
```

### 第 13 条 HPA 观察命令

```bash
kubectl -n enterprise-g12 get hpa g12-backend-hpa
kubectl -n enterprise-g12 describe hpa g12-backend-hpa
kubectl -n enterprise-g12 top pods
# 压测脚本与 2→4 副本前后截图存 evidence/06-hpa/
```

---

## 4. 2026-12-18 本轮交付实测（lhg，minikube / K8s v1.31.0 / namespace enterprise-g12）

> 本节记录**本轮把验收差距真正补上**时做过的操作，命令与输出都能在 `evidence/` 下按编号查到。
> 与第 1~3 节的历史条目并存：历史条目保留原记录，本节是最终交付环境的实测。

| # | 时间 | 动作 | 命令 | 结果 | 证据 |
|---|---|---|---|---|---|
| 20 | 12-18 00:20 | 启动 Docker 与 minikube 集群 | `Start-Process Docker Desktop`；`minikube start --driver=docker` | Docker 29.8.0 就绪；K8s **v1.31.0**，插件 storage-provisioner / metrics-server / default-storageclass 已启用 | `evidence/03-k8s-deploy/01-cluster-info.txt` |
| 21 | 12-18 00:33 | 两个镜像多阶段构建 | `docker build -t g12-api:v1 ./backend`、`-t g12-web:v1 ./frontend` | 后端 602MB（入口 `java -jar /app/app.jar`，运行用户 lsp）、前端 75.7MB（nginx）；`docker history` 可见 maven/node 构建层与最终运行层分离 | `evidence/01-image/01-images-list.txt` |
| 22 | 12-18 00:38 | 镜像进节点（cri-dockerd 运行时） | `docker save` → `docker cp` → `docker exec minikube docker load -i` | 首次直接 apply 出现 `ImagePullBackOff`（集群访问不了 registry）；把镜像载入节点 docker 守护后恢复 | `evidence/03-k8s-deploy/03-workloads.txt` |
| 23 | 12-18 00:39 | 提交前校验与部署 | `kubectl apply --dry-run=client -f k8s/` → `kubectl apply -f k8s/` | dry-run **18 个资源全部通过**；apply 后 3 个 Deployment、3 个 Service、PV/PVC、Ingress、HPA、NetworkPolicy×4、CronJob、PDB 全部创建 | `evidence/03-k8s-deploy/02-dry-run-and-apply.txt` |
| 24 | 12-18 00:41 | 存储与服务发现核对 | `kubectl get pvc`、`get endpoints` | PVC `g12-mysql-data` **Bound** 到 `g12-mysql-pv`（5Gi / RWO / g12-manual）；三个 Service 的 Endpoints 均非空 | `evidence/03-k8s-deploy/04-services-endpoints.txt`、`05-storage.txt` |
| 25 | 12-18 01:00 | Ingress 打通 | 镜像站拉 ingress-nginx 后改控制器 image 引用 → `kubectl get ingress` | `g12-ingress` host `g12.course.local`；`curl -H Host:` 访问 `/` 与 `/api/health` 均 **200** | `evidence/03-k8s-deploy/06-ingress-access.txt` |
| 26 | 12-18 00:44 | 空库灌 schema + seed 到集群 MySQL | `kubectl cp` → `mysql < schema.sql` → `mysql < seed.sql` | 两次均 exit=0；**16 张表**行数：sys_role 3 / sys_user 12 / lecture 10 / lecture_category 10 / registration 26 / status_log 28 / checkin_record 16 / feedback 10 / login_log 10 / operation_log 10 / notification 10 / lecture_material 10 / venue 25 / **venue_seat 3575** / venue_route 15 / password_reset_request 10 | `evidence/03-k8s-deploy/11-persistence.txt`、`README.md` §5.1 |
| 27 | 12-18 01:20 | 业务链路验证（经前端 Pod / 经 Ingress） | `wget http://g12-backend:8080/api/health`；`curl -H Host: g12.course.local .../api/auth/login` | health `{"code":0,"database":"UP"}`；admin / stu 登录均返回 JWT；学生报名 `POST /api/lectures/2010/registrations` 返回 `REGISTERED` | `evidence/03-k8s-deploy/06-ingress-access.txt`、`07-incident/g12/02-fix-and-recover.txt` |
| 28 | 12-18 01:13 | 删 MySQL Pod 验证持久化 | `kubectl delete pod <mysql>` → 等重建 → 比对行数 | 重建前 27 / 3575 / 12，重建后**完全一致**；PVC 仍 Bound 同一个 PV | `evidence/03-k8s-deploy/11-persistence.txt` |
| 29 | 12-18 01:19 | 滚动发布 v1 → v2 | `kubectl set image deploy/g12-backend api=g12-api:v2` → `rollout status` | `successfully rolled out`；旧 RS 缩到 0，新 RS 接 2 副本；`rollout history` 记录 revision | `evidence/05-release-rollback/g12/01-rollout-v2.txt` |
| 30 | 12-18 01:21 | 异常发布 + 回滚 | `set image ... g12-api:v9` → `describe`/`get events` → `rollout undo` | 新 Pod `ImagePullBackOff`（Failed to pull image）；因 maxUnavailable=0，旧 2 副本继续服务、health 仍 200；`undo` 后恢复 v2 | `evidence/05-release-rollback/g12/02-bad-release-and-undo.txt` |
| 31 | 12-18 01:16–01:19 | HPA 压测与扩缩容 | 节点内 24 路并发 `curl /api/health`；`get hpa` / `top pods` / `describe hpa` | 利用率 14% → **100%/60%**，副本 **2→3**（desired 一路上到 4），负载撤掉后回缩 2；`SuccessfulRescale` 事件可查 | `evidence/06-hpa/01-hpa-lifecycle.txt` |
| 32 | 12-18 01:21 | F2 故障注入与最小修复（INC-G12-001） | `patch svc` 改 selector → `get endpoints` → `patch` 回正确值 | 注入后 `/api/health` **503**、`g12-backend` Endpoints `<none>`、Pod 仍 Running；修复后 Endpoints 恢复、**200**、登录拿到 JWT | `evidence/07-incident/g12/01-inject-and-symptom.txt`、`02-fix-and-recover.txt` |
| 33 | 12-18 01:44–01:50 | compose 三服务实测与卷重建 | `docker compose --profile full config` → `up -d`（`WEB_PORT=18080`）→ `rm -sf mysql` → `up -d mysql` | 三服务 healthy；只有 frontend 发布端口（18080→80），`/` 与 `/api/health` 均 200；删容器重建后标记行与 3575 个座位不变 | `evidence/02-compose/01~04` |
| 34 | 12-18 00:30 | Java 21 构建链验证 | `JAVA_HOME=jdk-21.0.5` → `mvn -q -DskipTests package`；`javap`/字节码读取 | 构建 EXIT=0；`HealthController.class` **major version = 65**（Java 21）；JDK 21 起服务后 `/api/health` 返回 database/redis UP | `docs/runbook.md` 版本基线节 |

### 4.1 关于旧环境三项实验的说明（如实标注，避免当成新证据）

第 1 节第 16 条列的「CronJob 归档 3 行 / PDB eviction 429 与 201 / 删 Pod 后同卷」与
「NetworkPolicy 三组对照实测」，是 **2026-12-10 在旧的 kind 集群** 完成的。
本轮重采时这些实验**没有逐条重跑**，`evidence/03-k8s-deploy/09-cronjob-pdb.txt` 与 `08-networkpolicy.txt`
只保留**对象清单与现状**（CronJob/PDB/NetworkPolicy 均已创建、字段正确），不含当年的 429/201 输出。
答辩若被追问，按「当时环境做过、本轮以对象清单复核」如实回答，不把旧输出冒充新证据。
