# 环境前置状态与阻塞清单（lqk 份）

> 采集时间：2026-12-08（本机 Windows 直跑段为上午只读探测；VM 集群段为下午实测）
> 原则：证据必须来自真实命令输出；尚未跑通的条目一律标注「待环境」，不伪造截图、日志或副本数。
>
> **环境载体变更说明**：按分工约定不在主机 Windows 安装 Docker Desktop / minikube / kubectl，
> 容器与集群环境改在现成 VMware 虚拟机 `lqk` 内操控（SSH 192.168.184.154，用户 lqk）。
> 本文第 1 节为主机本机直跑实测；第 2 节为 VM 内集群与编排环境实测；第 3 节起为阻塞与对照。

## 1. 主机本机 Windows 直跑实测（上午，源码可独立构建）

| 项 | 实测结果 | 采集命令 |
|---|---|---|
| JDK | openjdk 17.0.21.1（基线 17.0.x，主版本 17 达标） | `java -version` |
| Node / npm | v22.23.2 / npm 10.9.8（基线 22.22.2 / 10.9.7，主版本达标） | `node -v` / `npm -v` |
| 后端编译 | `mvnw clean compile -DskipTests` 退出码 0，产出 99 个 `.class` | `backend/mvnw.cmd -q clean compile -DskipTests` |
| 后端打包 | mvnw clean package -DskipTests 退出码 0，产出 	arget/lecture-sign-platform-backend.jar（40,911,776 字节 ≈ 39.0MB fat jar） | ackend/mvnw.cmd clean package -DskipTests |
| 前端构建 | `npm run build` 退出码 0，`dist` 40 个产物、约 2521.6 KB | `frontend/npm run build` |
| MySQL 服务端 | MySQL 8.0.27 本机已装；经 `mysqld --defaults-file=...my.ini` 直起，3306 监听，root / lsp 账号可连通 | `Get-NetTCPConnection -LocalPort 3306`；mysql 客户端 `SELECT CURRENT_USER()` |
| MySQL 库表文件 | 数据目录下已见 7 张表 ibd：`sys_role / sys_user / lecture / registration / status_log / checkin_record / feedback` | 数据目录只读列举 |

> 编译 / 构建通过只证明源码可独立构建，**不替代**容器镜像构建（01-image）、Compose 编排（02-compose）与集群部署（03/05/06）证据。

## 2. VM 集群与编排环境实测（下午，现成 VMware 虚拟机 lqk）

### 2.1 主机与工具链

| 项 | 实测值 | 基线版本（env-baseline 1.3） | 偏差说明 |
|---|---|---|---|
| OS | Ubuntu 22.04.5 LTS，kernel 6.8.0-149，4 vCPU，7.7Gi 内存，根分区 59G / 可用 28G | — | — |
| Docker Engine | 29.8.0（build 88096ef） | Engine 26.x | 更新版本， compose 编排行为一致 |
| Docker Compose | v5.5.1 | v2.29 | 更新版本 |
| kubectl client | v1.37.2 | v1.30.2 | 更新，client 向后兼容 v1.30+ 集群 |
| minikube | v1.39.0（commit 7a9f6a8） | v1.34.0 | 更新版本 |
| 集群 Kubernetes | v1.37.0，containerd 2.3.4，单控制面节点 192.168.49.2 | — | 沿用既有 profile 版本 |
| metrics-server | v0.7.1，1/1 Running，`kubectl top nodes/pods` 可出指标 | v0.7.1 | **对齐基线** |
| MySQL 容器镜像 | mysql:8.0.40 | 8.0.40 | **对齐基线** |
| ingress-nginx | controller v1.15.1，1/1 Running，validation webhook 与 NGINX reload 正常 | — | 见 2.4 镜像处置说明 |

### 2.2 集群状态（实测命令输出）

- `minikube status`：host / kubelet / apiserver 均 Running，kubeconfig Configured。
- `kubectl get nodes -o wide`：`minikube Ready control-plane v1.37.0 192.168.49.2`。
- `kubectl top nodes`：节点 CPU 9%、内存 18%（采集时刻），metrics API 可用。
- 系统 Pod：coredns / etcd / apiserver / controller-manager / kube-proxy / scheduler / flannel /
  storage-provisioner / metrics-server 均 Running；ingress-nginx-controller Running；
  admission-create / admission-patch 两个 Job Completed。
- 项目命名空间 `lecture-sign-platform` 尚未创建（业务 Deployment 未部署，属 03-k8s-deploy 步骤）。

### 2.3 资源与既有 profile 说明

- 既有 minikube profile 沿用旧内存配置 3GiB（`3221225472` 字节）；基线启动参数
  `--cpus=2 --memory=4096` 对既有集群不生效（minikube 提示须先删集群才能改内存），
  当前沿用 3GiB，后续若压测内存紧张再评估删集群重建。
- 节点 2C / 3GiB 可满足单节点演示与 HPA 基线观察；压测扩容到 4 副本时需留意内存余量。

### 2.4 镜像 digest 处置记录（环境踩坑，非业务代码变更）

minikube v1.39 内置 ingress / metrics-server 模板按镜像 `@sha256:<digest>` 锁定版本，
该 digest 对应镜像在国内可达的阿里云 `google_containers` 镜像仓不存在（`not found` / NotFound），
Pod 出现 ImagePullBackOff。处置：在宿主机 `docker pull` 阿里云同 tag 版本镜像，
`minikube image load` 导入节点，并将 Deployment / Job 镜像改为不带 digest 的 tag 引用：

| 组件 | 实际采用镜像（去 digest，tag 固定） |
|---|---|
| metrics-server | `registry.cn-hangzhou.aliyuncs.com/google_containers/metrics-server:v0.7.1` |
| ingress controller | `registry.cn-hangzhou.aliyuncs.com/google_containers/nginx-ingress-controller:v1.15.1` |
| webhook 证书生成 | `registry.cn-hangzhou.aliyuncs.com/google_containers/kube-webhook-certgen:v1.6.9` |

> 注：admission Job 的 `spec.template` 字段不可变，无法 patch 镜像；采用删除旧 Job 后
> 按去 digest 清单重建的方式修复。后续不要再执行 `minikube addons enable ingress`，
> 否则内置模板会按 digest 重新覆盖镜像引用。

## 3. 其它阻塞（非 lqk 边界内可解）

- **后端 Dockerfile 缺失**：按分工 `backend/Dockerfile` 归 zjx（Maven → JRE 多阶段）。
  当前 `backend/` 下无 Dockerfile，`docker build -t lsp-api:v1 ./backend` 会失败；
  在 zjx 落地前，后端镜像、backend 容器、发布回滚（05）、HPA（06）与后端相关日志证据无法采集。
- **MySQL PVC 清单缺失**：`k8s/10-mysql-deploy.yaml` 引用 PVC
  `lecture-sign-platform-mysql-pvc`，但 `k8s/` 目录下缺 `04-mysql-pvc.yaml`；
  按分工 PV/PVC 归 zjx。2026-12-08 复查：集群 `kubectl get pvc -A` 与 `kubectl get pv` 均 No resources found，10-mysql-deploy 引用的 PVC 尚无绑定对象；client dry-run 不校验卷引用，真实 apply 前需补齐 PV/PVC 清单。
- **报名域适配 Bean 未接通**：`RegistrationReadPort` / `RegistrationTransitionPort`
  在后端无 implements 适配 Bean，归 lhg 落地；在此之前签到 / 评价写链路四接口真实接通受限。
- **本机 MySQL 未运行**：`/api/health` 返回 `database: UP` 的本机直跑证据需先在管理员终端
  启动本机 MySQL80 并确认 `lsp` 账号与 `LectureSignPlatform` 库就绪（该证据上午已采，见 `05-health-db-up.txt`）。

## 4. 受影响证据条目对照

| evidence 目录 | 负责人 | 条目 | 当前状态 |
|---|---|---|---|
| `02-compose/` | lqk | C-1 配置校验 | **已采集**，见 `01-compose-config.txt`（config --quiet 退出码 0） |
| `02-compose/` | lqk | C-2 起服务 / C-3 状态 / C-4 日志 | 待后端镜像与 full profile 构建；MySQL 单服务已可起 |
| `02-compose/` | lqk | C-5 卷重建持久化 | **已采集**，见 `05-volume-rebuild.txt`（7 表前后行数一致，数据不丢） |
| `04-logs-events/` | lqk（mysql + events） | E-1 MySQL Pod / E-2 MySQL 日志 / E-3 describe / E-4 集群 Events | 待项目部署到集群（MySQL Deployment 依赖 PVC 清单补齐）；**E-5 已本机直跑采集**，见 `05-health-db-up.txt`；只读链路核对见 `../api-readonly-check-lqk.txt`；统计角色守卫见 `../api-stats-role-guard-lqk.txt` |
| `05-release-rollback/lqk/` | lqk | R-1~R-7 基线 / v1→v2 / rollout / 历史 / v9 异常 / undo / 扩缩 | 待后端镜像 `lsp-api:v1/v2` |
| `06-hpa/` | lqk | H-1~H-7 基线 / describe / top / 压测前后副本 / 回落 | 待后端镜像；后端 Deployment 已声明 `requests.cpu: 250m`，HPA 利用率分母就绪 |

## 5. 环境就位后的剩余采集顺序

1. 待 zjx 落地后端 Dockerfile 与 PVC 清单、lhg 接通报名域适配后，在 VM 仓库目录
   `~/lecture-sign-platform` 完成镜像构建与 `kubectl apply -f k8s/` 部署。
   主机仓库每次提交后，需重新打包（排除 `node_modules/`、`target/`、`dist/`）
   经 SFTP 上传 VM 解压覆盖该目录，保证 VM 内代码与分支 HEAD 一致。
2. 采 02-compose 剩余项（C-2 `--profile full up -d --build` → C-3 `ps` → C-4 `logs`）。
3. 采 04 集群侧 MySQL 日志 / describe / Events（E-1~E-4）。
4. 按 `05-release-rollback/lqk/README.md` 跑发布 → 异常发布 → 回滚 → 扩缩（R-1~R-7）。
5. 按 `06-hpa/README.md` 采 HPA 基线 / describe / top，压测观察 2→4 副本与回落（H-1~H-7）。

> 命令序列与期望判据分别见各目录 README；本文件只记录前置状态与阻塞，不重复抄命令。
