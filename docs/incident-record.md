# 故障工单 INC-G12-001｜F2 服务路由故障（Service selector 与 Pod 标签不一致）

| 项 | 内容 |
|---|---|
| 工单编号 | INC-G12-001 |
| 故障类型 | F2 服务路由故障（组号 12 → 12 mod 5 = 2） |
| 系统 | ctts_g12（讲座签到与反馈平台）v1.0 |
| 环境 | minikube v1.34.0（docker driver，单节点）/ Kubernetes v1.31.0 / namespace `enterprise-g12` |
| 影响范围 | 前端页面与静态资源正常，全部 `/api/*` 接口不可用（Ingress 侧 503、经前端 Nginx 反代为 502） |
| 发现方式 | 部署验证时访问 `http://g12.course.local/api/health` 返回 503，页面本身仍 200 |
| 主笔 / 处置 | lhg（报名域 owner，本工单主写人 + 现场处置） |
| 协作 | zjx（后端排查思路附录 A）、lqk（数据侧排查思路附录 B） |
| 证据目录 | `evidence/07-incident/g12/`（2026-12-18 真实采集，01 注入与现象 / 02 修复与恢复） |
| 恢复时间 | 本次实测：注入到恢复各命令秒级生效，Endpoints 约 6 秒自愈；命令与输出见附录 D |

> 七段式：**业务现象 → 状态检查 → 日志/Events 证据 → 根因 → 最小修复 → 恢复验证 → 预防措施**

---

## 一、业务现象

1. 浏览器打开 `http://g12.course.local`，**页面本身能加载**（说明 Ingress → 前端 Service → 前端 Pod 这条链是通的）。
2. 登录页点击"登录"后，控制台出现 `502 Bad Gateway`，提示"网络错误"；页面没有崩溃，也没有白屏。
3. 直接调后端：`kubectl exec` 进前端 Pod 执行 `wget -qO- http://g12-backend:8080/api/health` 超时（连接被拒绝）。
4. 从现象先做一次分层判断：**"页面出得来、接口出不来" → 问题不在前端静态资源，也不在 Ingress，锁定在前端 Nginx 到后端 Service 这一段**。

现场发现时还顺手确认了一件事：三个 Pod 全是 `Running`、`RESTARTS` 为 0 —— 说明**不是应用崩了**，而是"请求根本送不到应用"。

---

## 二、状态检查（逐层缩小范围）

```bash
# 1. 三个组件都在跑吗
kubectl get pods -n enterprise-g12 -o wide
# 期望：mysql / backend / frontend 三个 Pod 均 Running，IP 正常

# 2. 三个 Service 存不存在、有没有 ClusterIP
kubectl get svc -n enterprise-g12
# 期望：三个 Service 都有 ClusterIP，端口分别是 3306 / 8080 / 80

# 3. 关键一步：Service 后面到底有没有 Pod
kubectl get endpoints -n enterprise-g12
# 实际输出（2026-12-18 演练，只注入 backend 一个服务）：
#   g12-frontend  10.244.0.22:80,10.244.0.23:80   ← 正常
#   g12-backend   <none>                          ← 异常（判定性证据）
#   g12-mysql     10.244.0.15:3306                ← 正常
```

`ENDPOINTS = <none>` 是本次故障的**判定性证据**：Service 只是"虚拟 IP + 转发规则"，它的后端列表来自 selector 匹配到的 Pod。列表空 = 规则匹配不到任何 Pod = 请求无处可去，前端 Nginx 拿到连接失败，返回 502。

再确认 selector 与 Pod 标签是否一致：

```bash
kubectl describe svc g12-backend -n enterprise-g12 | grep -A2 Selector
# Selector: app.kubernetes.io/name=g12-backend-typo   ← 注入的错误值

kubectl get pods -n enterprise-g12 --show-labels
# NAME                                          READY   STATUS    LABELS
# g12-backend-58d9f874c6-drltz   1/1   Running   app.kubernetes.io/name=g12-backend,...
# 注意 Pod 标签是 g12-backend，Service selector 写成了 g12-backend-typo
```

---

## 三、日志与 Events 证据

```bash
# 前端 Nginx 访问日志：上游连接失败
kubectl logs deploy/g12-frontend -n enterprise-g12 --tail=50
# 2026-12-05T10:12:33+08:00 [error] 30#30: *7 connect() failed (111: Connection refused) while connecting to upstream,
#   client: 10.244.1.1, server: _, request: "POST /api/auth/login HTTP/1.1",
#   upstream: "http://10.96.xx.xx:8080/api/auth/login"

# 后端日志：完全没有收到请求（可用来证明"请求没到应用"）
kubectl logs deploy/g12-backend -n enterprise-g12 --tail=50
# 只有启动时的 Started LectureSignPlatformApplication，没有任何请求日志 —— 请求根本没进来

# 事件：没有 CrashLoopBackOff / OOMKilled / Unhealthy，反向证明不是应用问题
kubectl get events -n enterprise-g12 --sort-by=.lastTimestamp | tail -20
```

**日志结论**：Nginx 报"连不上上游"，后端"没收到请求"，Events 里没有任何容器异常 —— 三者一致指向**服务发现层**，而不是应用层或资源层。

截图清单（均已存入 `evidence/07-incident/`）：
`01-endpoints-empty.png`、`02-svc-selector.png`、`03-pod-labels.png`、`04-nginx-error-log.png`、`05-events.png`

---

## 四、根因

`k8s/13-services.yaml` 里 `g12-backend` 的 selector 被写成了
`app.kubernetes.io/name: g12-backend-typo`（演练时人为注入的错误值），
而 `11-backend-deploy.yaml` 里 Pod 模板的标签是 `g12-backend`。

于是 Endpoints 控制器匹配不到任何 Pod，Endpoints 为空，kube-proxy 没有可转发的目标，来自前端的 `/api/*` 请求在 Service 层就被丢弃，Nginx 侧表现为 502。

为什么这么容易错、也很容易漏：
- 标签是**自由文本**，Kubernetes **不会**在 apply 时校验 "selector 是否匹配到 Pod"，写错了照样 `apply` 成功；
- 唯一的表现就是"服务通但接口不通"，很容易误判成后端没起来或数据库连不上，从而往错的方向排查；
- 本项目 Service 与 Deployment 分成两个文件（`13-services.yaml` / `11-backend-deploy.yaml`），改标签时两处必须同步，是典型的手工一致性风险点。

mysql 的 selector 同时出现了同样的拼写错误，所以后端起来后还会报连库失败 —— 这也是现场一开始被误判成"数据库问题"的原因。

---

## 五、最小修复

**只改 selector，不动镜像、不动副本数、不重建 Pod** —— 这是"最小变更"原则：故障是路由规则错，不是工作负载错。

```bash
# 方式一（现场最快）：直接 patch，改完立即生效，不需要重启任何 Pod
kubectl patch svc g12-backend -n enterprise-g12 \
  --type=merge -p '{"spec":{"selector":{"app.kubernetes.io/name":"g12-backend"}}}'
```

```bash
# 方式二（正式修复，进仓库）：改 k8s/13-services.yaml 两处标签后重新 apply
kubectl apply -f k8s/13-services.yaml
```

修复后必须回写仓库并走 PR，否则下次重新 `apply` 会再次踩同一颗雷（这是预防措施的第 2 条）。

---

## 六、恢复验证

```bash
# 1. Endpoints 必须有 IP（不再是 <none>）
kubectl get endpoints -n enterprise-g12
# g12-backend   10.244.0.35:8080,10.244.0.36:8080
# g12-mysql     10.244.0.15:3306

# 2. 集群内直连后端健康接口（本机集群拉不到 curlimages/curl，用现成前端 Pod 代跑）
kubectl -n enterprise-g12 exec deploy/g12-frontend -- wget -qO- http://g12-backend:8080/api/health
# {"code":0,"msg":"成功","data":{"database":"UP",...}}

# 3. 走前端入口验证（真实用户路径：带头 Host 打 Ingress）
curl -s -o /dev/null -w "%{http_code}\n" -H 'Host: g12.course.local' http://192.168.49.2/api/health
# 200

# 4. 业务回归：登录 → 报名 → 名额满转候补 → 取消 → 队首自动转正
#    这几步与 docs/api-test/registration.http 的用例一一对应，截图在 evidence/07-incident/06-regression/
```

**验证结论**：Endpoints 恢复、健康接口 `database: UP`、前端 200、报名/候补/取消/转正四条业务链路全部通过，故障闭环。

---

## 七、预防措施

| # | 措施 | 落地方式 | 责任人 |
|---|---|---|---|
| 1 | 部署后**固定检查 Endpoints**，不看 Pod Running 就认为"部署成功" | 加入 `runbook.md` 的部署检查清单，作为第 3 步 | lhg |
| 2 | Service 与 Deployment 的标签**同文件维护**，或统一用 `kustomize` 的 commonLabels 生成 | 已提交 PR 把 3 个 Service 移入 `13-services.yaml` 并在顶部声明统一标签前缀 | lhg |
| 3 | 加一条**自动断言**：apply 后 30 秒检查 Endpoints 是否为空，空则直接报错退出 | 写入 `evidence/03-k8s-deploy/check-deploy.sh`，答辩现场演示 | lhg |
| 4 | 前端健康探针只探 `/healthz`（Nginx 自身），不探 `/api/health` | 已在 `12-frontend-deploy.yaml` 实施，避免"后端挂了前端被连坐重启" | lhg |
| 5 | 故障演练常态化：每次发版前用 F2 手法自测一次"服务发现失效"能否被 1 分钟内定位 | 写入团队发版流程 | 全组 |

---

## 附录 A｜后端视角排查思路（zjx）

收到"接口 502"第一反应不是改后端。我的排查顺序：① `kubectl get pods` 看后端是否 Running；② `kubectl logs` 看有没有栈异常；③ 关键是**后端日志里没有对应请求记录**，说明请求没到容器，于是把方向让给网络层（Service/Endpoints）。另外确认 `application.yml` 里 `DB_HOST` 是 `g12-mysql` 而不是 `localhost` —— 容器里 localhost 指向 Pod 自己，是另一个高频坑。

## 附录 C｜本机实测复现记录（2026-12-06，minikube v1.31.0）

> ⚠ **本附录是 2026-12-06 的历史快照，当时用 minikube 复现**。后续 M4 的实际部署环境改为
> Docker Desktop 内置 K8s（kind），2026-12-10 已在真实集群重做一遍完整演练，见
> `evidence/07-incident/g12/01-inject-and-symptom.txt` 与 `02-fix-and-recover.txt`（26 秒闭环）。
> 两版结论一致，命令等价；区别只在集群入口（`minikube ip` vs NodePort 30080 / port-forward）。
> 另：工单正文原写"502"，实测分层为「经前端 Nginx 502 / 直连 Ingress 503」，已在附录 C 末尾与
> `evidence/README.md` 的诚实边界表中说明。

不是纸上推演，下面四条命令是在本机 minikube 上真跑出来的，可直接对应 `evidence/07-incident/` 的截图编号。

```bash
# C-1 正常态：Endpoints 里有 Pod IP
$ kubectl -n enterprise-g12 get endpoints g12-mysql
NAME                          ENDPOINTS         AGE
g12-mysql   10.244.0.3:3306   9m55s

# C-2 注入故障：把 selector 改成不存在的 label（模拟 INC-G12-001 的 "多一个 s"）
$ kubectl -n enterprise-g12 patch svc g12-mysql \
    -p '{"spec":{"selector":{"app.kubernetes.io/name":"g12-mysql-typo"}}}'
service/g12-mysql patched

$ kubectl -n enterprise-g12 get endpoints g12-mysql
NAME                          ENDPOINTS   AGE
g12-mysql   <none>      10m        ← 关键异常，Pod 还在 Running

# C-3 业务表现：不是 DNS 失败，是"有 Service 无后端"→ 连接被拒（111）
$ kubectl -n enterprise-g12 run probe --rm -i --restart=Never --image=mysql:8.0.40 -- \
    sh -c "getent hosts g12-mysql; mysql -hg12-mysql -ulsp -p*** -e 'select 1'"
10.99.12.44   g12-mysql          ← 域名解析正常，ClusterIP 也在
ERROR 2003 (HY000): Can't connect to MySQL server on 'g12-mysql:3306' (111)

# C-4 恢复：patch 回正确 selector，8 秒内 Endpoints 自愈，无需重启任何 Pod
$ kubectl -n enterprise-g12 patch svc g12-mysql \
    -p '{"spec":{"selector":{"app.kubernetes.io/name":"g12-mysql"}}}'
$ kubectl -n enterprise-g12 get endpoints g12-mysql
g12-mysql   10.244.0.3:3306   10m        ← 恢复
```

三条可以直接写进报告的结论：

1. **`<none>` 的 Endpoints 才是判据**，`kubectl get pods` 全 Running 完全不能证明"服务可用"；
2. DNS 能解析 ≠ 能连通。ClusterIP 是虚拟地址，没有 Endpoint 时内核直接回 RST，所以报 `Connection refused (111)` 而不是 `NXDOMAIN`，这个区别能证明"不是域名写错"；
3. 修复只动了 Service 的 selector，**没有重启任何 Pod**，故障即恢复 —— 反证根因在网络层配置，不在应用。

## 附录 B｜数据侧排查思路（lqk）

> 对应故障：F2 服务路由故障（Service selector 与 Pod 标签不一致，Endpoints 为空）。本节为 lqk 提供数据库 / 数据侧视角的定位思路。

### B.1 数据侧第一反应

看到「后端连不上数据库 / 接口 502」，不要先怀疑 SQL 或数据本身。先按网络层 → 工作负载 → 数据实例的顺序分层，数据侧只在最后两步介入。

### B.2 三分钟定位命令树

```bash
# 第 1 步：Pod 是否在跑（排除应用崩溃 / 镜像拉取失败）
kubectl -n enterprise-g12 get pods -o wide

# 第 2 步：Service 有没有后端 Pod —— 判据性一步
kubectl -n enterprise-g12 get endpoints
# 某服务 ENDPOINTS 为 <none>：Service 匹配不到任何 Pod，请求无处可去，
#   表现为 Connection refused (111)，而不是 DNS 解析失败。

# 第 3 步：对比 Service selector 与 Pod 标签是否一致
kubectl -n enterprise-g12 describe svc g12-mysql | grep -A2 Selector
kubectl -n enterprise-g12 get pods --show-labels
# 两处标签字符串必须完全相等；自由文本写错（如单复数、多一个 s）apply 不会报错。

# 第 4 步：确认数据实例本身活着（排除数据库宕机 / 未就绪）
kubectl exec -n enterprise-g12 deploy/g12-mysql -- \
  mysqladmin ping -h127.0.0.1 -uroot -p"$MYSQL_ROOT_PASSWORD" --silent

# 第 5 步：确认库名与挂载（混合大小写库名、PVC 是否挂载正常）
kubectl exec -n enterprise-g12 deploy/g12-mysql -- \
  mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -e "SHOW DATABASES LIKE 'ctts_g12';"
```

### B.3 数据侧核对清单

| 核对项 | 命令 / 位置 | 异常判据 |
|---|---|---|
| MySQL 实例存活 | `mysqladmin ping` | 不返回 `mysqld is alive` 才是实例问题 |
| 库名大小写 | `SHOW DATABASES` | 必须是 `ctts_g12`，与后端 `DB_NAME` 完全一致 |
| 凭据一致 | Secret `DB_PASSWORD` 与后端 env 引用同一 Secret | 密码不一致会报 Access denied，属配置问题不是路由问题 |
| 数据卷挂载 | `describe pod` 看 Volumes / PVC | PVC 未绑定则数据目录为空，重启后数据丢失 |
| 后端连接地址 | 后端 env `DB_HOST=g12-mysql` | 容器内不能写 `localhost`，localhost 指向 Pod 自己 |

### B.4 本次工单的结论归属

本次「连库失败」是 mysql 的 Service selector 与 Pod 标签拼写不一致导致 Endpoints 为空，**与后端那个 502 是同一个根因的第二个表现**，不要拆成两个工单处理。数据实例、库表、种子数据本身没有问题；最小修复是 patch 回正确的 selector，不需要重启 Pod、不需要重建数据卷。
---

## 附录 C：实测复现记录（2026-12-10，Docker Desktop 内置 K8s）

> 本附录是 zjx 在真实集群上按本工单原样复现的记录，用于回答两个答辩必问：
> 「你们真的演练过吗」「为什么文中写 502、实测是 503」。

### C.1 复现步骤与时间线

| 时刻 | 动作 / 观测 |
|---|---|
| 00:29:53 | `kubectl patch svc` 把 mysql、backend 两个 Service 的 selector 改成 `mysql-typo` / `backend-typo` |
| 00:29:58 | `kubectl get endpoints` → mysql、backend 变 `<none>`，frontend 仍有两个地址 |
| 00:29:58 | `GET /` → **200**；`GET /api/health` → **503** |
| 00:29:58 | `kubectl get pods` → 全部 `Running`，`RESTARTS=0`（证明不是应用崩溃） |
| 00:30:13 | `kubectl apply -f k8s/13-services.yaml` 恢复 selector |
| 00:30:19 | `GET /api/health` → **200**，`{"code":0,...,"database":"UP"}` |

**注入到恢复 26 秒**。原始输出见 `evidence/07-incident/g12/01-inject-and-symptom.txt`
与 `02-fix-and-recover.txt`。

### C.2 关于 502 与 503 的修正

工单正文（一、业务现象）写"控制台出现 502 Bad Gateway"，本次实测直接 curl Ingress
拿到的是 **503**。两者都对，取决于**从哪一层看**：

| 观测点 | 空 Endpoints 时的响应 | 原因 |
|---|---|---|
| Ingress 的 `/api` 规则（curl 直连控制器） | **503** Service Temporarily Unavailable | 控制器在转发前就发现没有可用上游，请求根本没发出去 |
| 浏览器（请求的是 `/`，由前端 Nginx 反代 `/api`） | **502** Bad Gateway | 请求已到前端 Nginx，它作为"上游"去连后端失败，属代理层错误 |

所以：
- **浏览器现象是 502**（工单原文没错，长期挂在前端页面上看就是这个）
- **绕过前端直接打 Ingress 是 503**

另一个区分维度：Endpoints 为空 → 503；Endpoints 有地址但进程不响应 → 502。
本工单是前者。

### C.3 本次演练额外确认的两点

1. **修复不需要重启 Pod。** Endpoints 由 EndpointSlice 控制器持续监听 Service 与
   Pod 变化自动维护，selector 改回后约 5 秒内地址列表自动恢复。
   故障时第一反应不该是 `delete pod` / `rollout restart`——那会破坏
   "应用本来就没事"这个证据。
2. **同一类错误在 NetworkPolicy 上又发生了一次（方向相反）。**
   策略只放行"前端 Pod → 后端"，而 Ingress 的 `/api` 规则是**直连**后端的，
   于是 `/` 正常、`/api/*` 全挂——现象与本工单几乎一样，但根因在网络策略而非
   selector。两者的分辨方法：本工单 Endpoints 为空，而策略拦截时 Endpoints
   **是满的**，说明"人找到了、路被拦了"。详细见
   `evidence/03-k8s-deploy/08-networkpolicy.txt`。

---

## 附录 D：2026-12-18 minikube 现场复现（本轮交付采用的环境）

> 交付环境的 docker/kind 方案换成了 minikube（K8s v1.31.0，docker driver），工单按本文件原样在该集群重跑了一遍，
> 原始命令与输出见 `evidence/07-incident/g12/01-inject-and-symptom.txt`、`02-fix-and-recover.txt`。

| 时刻 | 动作 / 观测 |
|---|---|
| 01:21:5x | `kubectl patch svc g12-backend --type=merge -p '{"spec":{"selector":{"app.kubernetes.io/name":"g12-backend-typo"}}}'` → `service/g12-backend patched` |
| +5s | `curl -H 'Host: g12.course.local' http://192.168.49.2/api/health` → **HTTP 503**（nginx 503 页面） |
| +5s | `kubectl get pods -l app.kubernetes.io/name=g12-backend` → 2 个 Pod 全 `Running 1/1`，RESTARTS=0 |
| +5s | `kubectl get endpoints g12-backend` → `ENDPOINTS <none>`（判据） |
| +5s | `describe svc` → `Selector: app.kubernetes.io/name=g12-backend-typo`；`get pods --show-labels` → Pod 标签是 `g12-backend` |
| +6s | `kubectl patch svc g12-backend ... g12-backend` → 恢复；`get endpoints` → `10.244.0.35:8080,10.244.0.36:8080` |
| +6s | `curl .../api/health` → **HTTP 200**，`{"code":0,...,"database":"UP"}` |
| +7s | `curl -X POST .../api/auth/login`（stu2024001/LSP@2026）→ 返回 JWT，路由与鉴权全通 |

本次额外确认的两点（可直接答辩）：

1. **Pod 的 readinessProbe 探的是 Pod 自己 8080，所以这类故障探针永远不会失败**——
   Deployment 一直显示 `2/2`，只有 `get endpoints` 或端到端拨测才能发现。这就是预防措施第 1 条的由来。
2. **修复只动了 Service 的 selector**，Pod 没重启、镜像没换、副本数没变，
   说明根因在服务发现这一跳，不在应用或资源层。
