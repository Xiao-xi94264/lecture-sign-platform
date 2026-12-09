# 答辩演示脚本（5 分钟版）

> **设计原则**：现场能演的不讲 PPT 里有的；能一条命令演完的不点三层菜单。
> 5 分钟里必须让评委看到四门课各一个「真的跑起来了」的画面。
> 演练过 3 次以上再上台。**任何一步失败都有 Plan B，写在每节末尾。**

## 0. 上台前 10 分钟检查（不在计时内）

```bash
# 1. 容器三服务健康（应用演示用这条链路）
docker compose --profile full ps

# 2. 集群就绪（基础设施演示用这条链路）
kubectl get nodes
kubectl -n lecture-sign-platform get pods

# 3. Ingress 端口转发（K8s 演示依赖它，断了现场就演不了）
kubectl -n ingress-nginx port-forward svc/ingress-nginx-controller 8090:80
```

三条都 OK 再上台。**任一条不通，就只用 compose 演（8081），跳过 K8s 段**，把 K8s 讲成"已有实测证据见 evidence 目录"，损失 90 秒但不会翻车。

- 演示账号：管理员 `admin` / 学生 `stu2024001`，密码统一 **`LSP@2026`**
- 浏览器预开两个标签页：`http://127.0.0.1:8081`（compose）与 `http://127.0.0.1:8090`（需 hosts 或改用下面的 curl）

## 1｜0:00–0:30　定位（30 秒）

**说**：「我们做的是讲座签到与反馈平台。一场讲座从发布、报名（含候补）、签到、听讲到评价、归档，全流程闭环。一套代码同时满足 JavaWeb、MVVM、Docker、高级数据库四门课。」

**做**：直接打开首页，不要停。

> 不要说"我们用了 Spring Boot + Vue + MySQL + Docker"这种技术清单——评委听得懂技术，想知道的是**业务闭环**和**你解决了什么难点**。

## 2｜0:30–1:40　业务主流程（70 秒，三个页面走完）

| 时间 | 动作 | 页面 | 一句话说明 |
|---|---|---|---|
| 0:30 | 用 `admin` 登录 | `/login` | 「JWT 鉴权，角色路由守卫」 |
| 0:40 | 打开讲座列表，用**分类**下拉筛一次 | `/lectures` | 「分类是弱归属，一次 GROUP BY 算出每类讲座数，不逐条 count」 |
| 0:55 | 新建一场讲座（选分类、填容量 0=不限） | `/lectures` → 表单 | 「容量写 0 表示不限名额」 |
| 1:10 | 用 `stu2024001` 登录，报名该讲座 | `/lectures/:id` | 「名额满了自动转候补，队首序号 1」 |
| 1:20 | 打开「我的报名」，点进详情看**状态时间线** | `/registrations/:id` | 「每次流转都写 status_log，时间线可追溯」 |
| 1:35 | 打开签到页，填签到码核销 | `/checkin` | 「自助签到与批量核销两条路径」 |

**Plan B**：任何一个页面白屏，立刻切到 curl（命令见第 5 节），只讲返回的 `code=0`。

## 3｜1:40–2:40　数据库（60 秒，只讲两个反直觉）

**不要背五项技术清单**，挑最有杀伤力的两个讲：

### ① 20 人抢 5 个名额不超卖（20 秒）

**说**：「三道防线：唯一键挡重复、`FOR UPDATE` 的 next-key 锁串行化、状态机条件更新。实测 20 并发抢 5 个名额，**恰好 5 条 REGISTERED + 15 条 WAITLISTED**，894 毫秒，没有一条超额。」

**做**：`database/evidence/02-transaction-concurrency-result.txt` 翻到场景 A，指着那两行数字。

### ② 深分页优化省的不是扫描行数（40 秒）

**说**：「深分页 540ms，延迟关联降到 170ms。但我要主动纠正一点：**省的不是扫描行数，是回表次数**——把 40 万次回表压成 20 次。我一开始以为省的是扫描行数，实测后发现扫描行数几乎没变。」

**主动补一刀**（这句最能加分）：「同一个索引在深分页场景下反而更慢——强制走索引 1154ms，比不加索引的 540ms 慢一倍。所以『加索引一定更快』是错的，看场景。」

**Plan B**：如果评委追问 EXPLAIN 细节，答「用 `EXPLAIN ANALYZE` 取 actual time 与 actual rows，不看 type 字段猜」。

## 4｜2:40–3:20　Docker（40 秒）

**说**：「两个镜像，后端 542MB、前端 75MB，差 7 倍。都是多阶段构建：后端编译期用 Maven 镜像拉依赖打包，运行期只 COPY jar 到 JRE 镜像，最终镜像里没有 Maven 仓库和源码。不分层就是 GB 级。」

**做**：`docker images | grep lsp` 一条命令，指着体积两列。

**再补一句**（A2 硬验收点）：「删掉 MySQL 容器重建，**12 张表逐表行数完全一致，合计 132 万行**——删的是容器不是具名卷。」

## 5｜3:20–4:40　K8s（80 秒，三个动作）

### 动作一：Endpoints 非空（15 秒）

```bash
kubectl -n lecture-sign-platform get endpoints
```

**说**：「三个 Service 的 Endpoints 都非空。这一列是空的就说明 selector 没选中 Pod——这也是我们的故障工单 F2。」

### 动作二：现场注入故障再修回来（35 秒）★最有说服力

```bash
# 1) 注入：把 selector 改成不存在的标签
kubectl -n lecture-sign-platform patch svc lecture-sign-platform-backend \
  --type=merge -p '{"spec":{"selector":{"app.kubernetes.io/name":"backend-typo"}}}'

# 2) 现象：Endpoints 变 <none>，但 Pod 全 Running
kubectl -n lecture-sign-platform get endpoints
kubectl -n lecture-sign-platform get pods

# 3) 修复：apply 回去，不重启任何 Pod
kubectl apply -f k8s/13-services.yaml
kubectl -n lecture-sign-platform get endpoints
```

**说**：「注意 Pod 全是 Running、RESTARTS=0——**不是应用崩了，是人没找对**。所以第一反应不该是 `delete pod`，那会毁掉证据。从注入到恢复 26 秒。」

### 动作三：HPA 现状（30 秒）

```bash
kubectl -n lecture-sign-platform get hpa
kubectl -n lecture-sign-platform top pods | grep backend
```

**说**：「2~4 副本按 CPU 60% 伸缩。实测扩到 4 再缩回 2，扩得快缩得慢是因为默认 300 秒缩容稳定窗口——宁可多留副本，不要反复横跳。」

**Plan B**：patch 命令打错导致 Service 真的挂了 → 立刻 `kubectl apply -f k8s/13-services.yaml` 恢复，然后说「这就是刚才演示的故障，我们现场修回来了」。

## 6｜4:40–5:00　收尾（20 秒）

**说**：「所有结论都有证据，不是估算。`evidence/` 下 8 个目录，每份都有采集脚本（`collect-*.sh`），**任何人跑一遍都能复现同样的输出**。我们也把踩过的坑写进去了——包括我自己写错、后来按实测改正的 5 处结论。」

**这句是设计过的**：主动承认修正，比被评委抓出来强得多。

---

## 5｜备用 curl 清单（页面出问题时用）

```bash
# 登录拿 token
T=$(curl -s -H "Content-Type: application/json" -X POST \
  http://127.0.0.1:8081/api/auth/login \
  -d '{"username":"admin","password":"LSP@2026"}' \
  | sed -n 's/.*"token":"\([^"]*\)".*/\1/p')

# 分类列表（含每类讲座数）
curl -s -H "Authorization: Bearer $T" http://127.0.0.1:8081/api/categories

# 讲座分页
curl -s -H "Authorization: Bearer $T" "http://127.0.0.1:8081/api/lectures?page=1&size=2"

# 统计总览（到场率、均分）
curl -s -H "Authorization: Bearer $T" http://127.0.0.1:8081/api/stats/overview
```

经 Ingress 时把 `http://127.0.0.1:8081` 换成 `http://127.0.0.1:8090` 并加 `-H "Host: lecture-sign-platform.course.local"`。

---

## 6｜三分工：谁演哪段

| 段 | 内容 | 主讲 | 备注 |
|---|---|---|---|
| 1–2 | 定位 + 业务主流程 | **lhg**（报名域是他写的，讲得最顺） | zjx 待命切页面 |
| 3 | 数据库两项反直觉 | **zjx** | 数字必须张口就来 |
| 4 | Docker 镜像与持久化 | **lqk** | 镜像与 compose 是他主笔 |
| 5 | K8s 三个动作 | **zjx** | 只有他完整跑过全流程 |
| 6 | 收尾 | **zjx** | — |

---

## 7｜三件绝对不要做的事

1. **不要现场 `docker compose up --build`**。构建要几分钟，5 分钟演示会全耗在等进度条。服务提前起好。
2. **不要现场跑百万造数或 binlog 恢复**。这两个各要几十秒到几分钟，讲结论 + 指证据文件即可。
3. **不要说「应该」「大概」「我记得」**。答不上来就说「这个数字我记不准，证据在 evidence 某文件，会后可以查」——比编一个数强得多。
