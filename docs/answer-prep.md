# 答辩题库（45 题）自测清单

> **关于题数**：执行计划里写的是「42 题」。实际按四门课评分点梳理出 **45 题**，多出 3 题。
> 题库宁多勿少：**多覆盖一个死角，现场翻车的概率就少一分**。

> **用法**：每人先自测自己标记的那几题，答不上来的回到「出处」列去读原始代码或证据。
> **原则**：每题都必须能指到**具体文件或具体命令输出**，不允许凭印象作答。
> 标 ⚠ 的是「容易被问倒」的题，答辩前必须过一遍。

## 阅读约定

- `R-` = `docs/requirements.md`；`D-` = `docs/database-design.md`；`A-` = `docs/adr/`
- `E-` = `evidence/` 下的相对路径
- 涉及数字的答案，全部来自本机实测，可在对应证据文件里复算

---

## 一、业务与需求（4 题）

### 1. 用一句话说清你们做了什么

- **谁答**：三人
- **答**：一个讲座从发布、报名（含候补）、签到、听讲到评价、归档的完整闭环平台，一套代码同时满足 JavaWeb、MVVM、Docker、高级数据库四门课的验收。
- **出处**：`R-` 第 2 章；六个业务域代码在 `backend/src/main/java/com/lecturesignplatform/`

### 2. 为什么分六个业务域，而不是按技术分层（controller/service/mapper 各一个大包）

- **谁答**：zjx
- **答**：分域是为了让三个人能并行改代码而不互相踩。`auth` / `lecture` / `registration` / `checkin` / `feedback` / `stats` 各自闭合，跨域只能走 `port` 包里的接口（`UserLookupPort`、`LectureQueryPort`、`RegistrationReadPort`、`RegistrationTransitionPort`），谁都不许注入别人的 Mapper。
- **出处**：`backend/.../*/port/` 下的接口定义；`docs/contribution-table.md` 第 2 节的分项明细（按域列类）

### 3. 讲座有哪几个状态，存在库里是什么类型

- **谁答**：zjx
- **答**：6 态，按流转顺序 `DRAFT(0) → PUBLISHED(1) → CLOSED(2) → ONGOING(3) → FINISHED(4) → ARCHIVED(5)`。库里存 **int code**，跨域适配层用 `LectureStatus.ofNullable(code).name()` 转字符串对外。
- **追问准备**：为什么删掉了 `CANCELLED`——与报名域的 6 态划分冲突，且业务上"取消的讲座"等价于直接归档，多一个状态没有分支处理。
- **出处**：`common/enums/LectureStatus.java`

### 4. ⚠ 报名状态的类型和讲座不一样，为什么

- **谁答**：lhg（被问到时 zjx 可补）
- **答**：**刻意的**。`lecture.status` 存 int code，因为要按序比较（判断"是否已发布""是否已结束"）；`registration.status` 存**枚举名**（`'ATTENDED'`、`'EVALUATED'`），因为报名单的每一次流转都要人看得懂、要在 `status_log` 里留痕给人查。
- **追问准备**：两套口径混用会出事——用 `status IN (3,4)` 查报名单会返回 0 行。本项目写 SQL 前必查表结构。
- **出处**：`E-08-e2e/01-business-chain.txt` 第 2.1 节记录了踩这个坑的经过

---

## 二、数据库设计（10 题）

### 5. 一共几张表，为什么是这些

- **谁答**：三人
- **答**：12 张。`sys_role` / `sys_user` / `lecture_category` / `lecture` / `registration` / `status_log` / `checkin_record` / `feedback` / `lecture_material` / `login_log` / `operation_log` / `notification`。
- **⚠ 必须主动交代**：其中 4 张（`lecture_material`、`login_log`、`operation_log`、`notification`）**只有 DDL、种子和防篡改触发器，没有业务代码接入**。正确答案是"表与约束已就位、写入侧未接入"，**不要说"功能完整"**。
- **出处**：`D-` 全篇；`docs/contribution-table.md` 第 2.4 节

### 6. ⚠ 那 4 张没接入的表是不是凑数

- **谁答**：zjx
- **答**：不是凑数，是**设计与实现的进度差**。它们的价值在约束层已经生效：`login_log` 和 `operation_log` 各有一对 `BEFORE UPDATE` / `BEFORE DELETE` 触发器，任何篡改与删除都会被拒——审计表的只追加语义在数据库层被强制，不依赖应用代码自觉。这恰好是高级数据库课要考的点。写入侧代码未做，如实说。
- **出处**：`database/triggers/01_audit_and_capacity.sql` 第 86~130 行；`E-03-k8s-deploy/18-cluster-addons.txt`

### 7. 为什么域内建物理外键，跨域不建

- **谁答**：zjx
- **答**：域内（如 `registration → lecture`）加外键是免费的兜底，能挡住应用层漏判。跨域不建，因为"四份分片可独立执行"是项目前提，跨域外键会让总装顺序变成强耦合；且逻辑删除（`deleted=1`）与物理外键语义冲突——父表逻辑删了，子表还在。
- **出处**：`A-0002`；`D-` 第 1 节、第 8 节

### 8. 统计域查了三张表，那不就跨域了

- **谁答**：lqk
- **答**：统计域是**只读聚合**，例外但有三条硬约束：① JOIN 只能写在 `stats/mapper` 且只能是 SELECT；② 只 JOIN 稳定标识（id），不 JOIN 可变的展示字段；③ 每条 JOIN 必须写清理由。这样统计不依赖别人的 Service，也不会因为别人改字段而崩。
- **出处**：`A-0003`；`stats/mapper/StatsMapper.java`

### 9. `capacity` 为 0 是什么意思

- **谁答**：lhg
- **答**：`0` 或 `<=0` 都表示**不限名额**。用 0 而不是 NULL 表示不限，是因为 MySQL 唯一索引允许多 NULL，但容量语义上 NULL 应该表示"未设置"，会和"不限"混淆。
- **出处**：`D-` 第 6 节；`registration` 域的容量校验

### 10. `username` 唯一键为什么不含 `deleted`

- **谁答**：zjx
- **答**：逻辑删除后**不允许复用**。若唯一键是 `(username, deleted)`，删掉张三再注册一个张三会成功，但历史报名单、签到记录指向的是"哪个张三"就说不清了。宁可让用户换个名字，也不让历史数据产生歧义。
- **追问准备**：`student_no` 是**可空唯一**——MySQL 唯一索引允许多个 NULL，正好表达"只有学生才有学号"。
- **出处**：`D-` 第 5 节

### 11. `lecture_category` 这张表解决了什么

- **谁答**：zjx
- **答**：分类是讲座的弱归属——讲座可以没有分类（`categoryId` 为 NULL），分类被引用时不能删。实现上给了 4 个接口（列表/新建/改/删），列表用一次 `GROUP BY` 算出每个分类下的讲座数，不逐条 count。
- **⚠ 哨兵值**：`categoryId = 0` 不是真实 ID，是哨兵——查询时表示"筛选未分类"（`IS NULL`），更新时表示"清空分类"（`SET NULL`）。因为 `null` 已经被"不修改该字段"占用了。
- **出处**：`lecture/service/impl/CategoryServiceImpl.java`；`R-` 9.2 讲座分类节

### 12. 逻辑删除怎么做的，会不会和唯一键打架

- **谁答**：三人
- **答**：MyBatis-Plus 的 `@TableLogic` 统一给 `deleted` 字段做逻辑删除。冲突处理见第 10 题：用户名的唯一键**不含** deleted 是刻意设计；而 `checkin_record` 与 `feedback` 用 `(registration_id, deleted)` 唯一键——一张报名单最多一条有效签到、一条有效评价。
- **出处**：`common/config/MybatisPlusConfig.java`；`D-` 第 9 节

### 13. 种子数据为什么用手写固定 ID 而不是雪花 ID

- **谁答**：zjx
- **答**：跨分片引用需要 ID 可预期。`seed.sql` 里用户是 1001~1010、讲座是 2001~2010、报名是 3001~3014，这样 `registration` 分片可以写死引用 `lecture_id = 2003`，不必先查再插。运行时产生的数据才用雪花。
- **出处**：`database/seed.sql`

### 14. 数据库名为什么是混合大小写的 `LectureSignPlatform`

- **谁答**：zjx
- **答**：Windows 上 MySQL 默认 `lower_case_table_names=1`（不敏感），Linux 容器是 `0`（敏感）。所以 `.env`、`MYSQL_DATABASE`、命令行、JDBC 四处写法必须**完全一致**，否则本机跑通、容器里报表不存在。四份分片内部不写 `USE`、不写库名，由命令行指定，从根上避免这个问题。
- **出处**：`database/modules/*.sql` 顶部注释；`compose.yaml`

---

## 三、并发与事务（5 题）

### 15. ⚠ 20 个人同时抢 5 个名额，会不会超卖

- **谁答**：lhg
- **答**：不会，三道防线。① `(lecture_id, user_id)` 唯一键挡住重复报名；② `SELECT ... FOR UPDATE` 的 next-key 锁把同一场讲座的报名串行化；③ 状态机的条件更新（`WHERE status = 'REGISTERED'`）挡住并发改状态。
- **实测**：20 并发抢 5 个名额 → 恰好 **5 条 `REGISTERED` + 15 条 `WAITLISTED`**，总耗时 894ms，没有任何超额。
- **出处**：`database/evidence/02-transaction-concurrency-result.txt` 场景 A

### 16. 光靠唯一键不行吗

- **谁答**：lhg
- **答**：不行。唯一键只能保证"同一个人不重复报名"，管不了"报名总数不超过容量"。容量是聚合条件（`COUNT(*) < capacity`），必须先锁住这场讲座再数，否则两个人同时数到 4、同时插成 5 和 6。
- **出处**：同上，场景 B 是 5 轮 × 20 直连 INSERT，每轮恰好 5 条通过，其余返回 `LSP-20002`

### 17. 触发器里也有一条容量守卫，那不是重复了吗

- **谁答**：zjx
- **答**：是**第二道兜底**，不是重复。应用层的锁只在「走 Service 报名」时生效；如果有人绕过应用直接 INSERT（运维脚本、数据修复、导入），应用层的锁完全不起作用。触发器 `trg_registration_capacity_guard` 在数据库层再拦一次。
- **原则**：触发器只做应用层**不做**的兜底，不重复应用层的业务判断，否则两边口径会漂移。
- **出处**：`database/triggers/01_audit_and_capacity.sql` 第 47~85 行

### 18. ROLLBACK 之后数据到底还在不在，你们验过吗

- **谁答**：lhg
- **答**：验过。场景 C：`START TRANSACTION` → INSERT → `ROLLBACK`，表内 0 行；同一条 INSERT 后 `COMMIT`，表内 1 行。
- **出处**：`database/evidence/02-transaction-concurrency-result.txt` 场景 C

### 19. 隔离级别对你们有影响吗

- **谁答**：lhg
- **答**：有，实测过。REPEATABLE READ 下同一事务内两次查询结果都是 1（快照读）；切到 READ COMMITTED 后第一次 1、第二次 2（能看到别人已提交的插入）。
- **为什么用 RR**：MySQL 默认，且本项目报名场景需要"同一事务内看到的容量数稳定"。
- **出处**：同上，场景 D

---

## 四、索引与性能（5 题）

### 20. ⚠ 举一个加索引前后差别最大的例子

- **谁答**：zjx
- **答**：「我的报名」列表：加索引前 **320ms / 扫描 500,015 行**，加索引后 **0.075ms / 扫描 2 行**。候补队首查询从 389ms 降到 0.050ms。
- **出处**：`database/evidence/01-index-optimization-result.txt`

### 21. ⚠ 有没有加了索引反而更慢的情况

- **谁答**：zjx
- **答**：有。深分页场景：不加索引走全表扫 **540ms**；强制走新建的 `(applied_at, id)` 索引 **1154ms，慢了一倍多**。原因是深分页要取第 N 页，走索引定位后仍要回表取 20 行×偏移量，反而多了一次索引扫描。
- **为什么保留这个索引**：它在「按报名时间排序取前几页」的正常场景下有效，深分页有专门的解法（下一题）。
- **出处**：`database/evidence/01-index-optimization-result.txt` 场景 7a / 7b

### 22. ⚠ 深分页怎么优化的，优化的到底是什么

- **谁答**：zjx
- **答**：用**延迟关联**：先在索引上只取主键（覆盖索引，不回表），再用这 20 个主键回表取整行。**540ms → 170ms（3.2×）**。
- **⚠ 关键点（说错会很尴尬）**：省的不是"扫描行数"，而是**回表次数**——把 40 万次回表压成了 20 次。我最初以为省的是扫描行数，实测后发现扫描行数几乎没变，结论已改正。
- **出处**：同上，场景 7c 及该文件末尾的"反直觉结论"一节

### 23. 怎么证明索引真的被用上了

- **谁答**：zjx
- **答**：用 `EXPLAIN ANALYZE` 取 `actual time` 与 `actual rows`，不看 `type` 字段猜。对比时用 `IGNORE INDEX` / `FORCE INDEX` 在同一条数据上做对照，排除数据差异。
- **⚠ 前提**：必须在**有数据的区间**上验。我第一次在只有 200 条已发布讲座的表上测分类筛选，只快了 1.3×，看起来"索引没用"——实际是数据量太小。
- **出处**：同上；`database/evidence/01-index-optimization.md`

### 24. 登录日志查询也在优化里，为什么

- **谁答**：zjx
- **答**：`login_log` 是典型的「按用户 + 时间倒序」查询。加 `(user_id, login_time)` 组合索引后 **689ms → 0.864ms**。这类日志表增长快，索引收益最大。
- **出处**：同上

---

## 五、约束与数据完整性（3 题）

### 25. 唯一键、外键、CHECK 三种约束分别挡住了什么

- **谁答**：zjx
- **答**：唯一键挡"重复"（重复报名、重复签到、重复评价）；外键挡"孤儿"（报名指向不存在的讲座）；CHECK 挡"越界"（评分必须在 1~5）。
- **实测**：违反时 MySQL 报 `1452`（外键失败）8 次、`1062`（唯一键冲突）7 次、`3819`（CHECK 失败）2 次，共 17 条预期错误。
- **出处**：`database/evidence/03-constraints-result.txt`

### 26. ⚠ 约束脚本为什么一开始"看起来没生效"

- **谁答**：zjx
- **答**：因为我漏了 `SET NAMES utf8mb4`。中文被二次编码，插入时报 `1406` / `1366`（字段超长 / 值不正确），被误判成"约束没生效"。加上 `SET NAMES` 后 17 条错误全部按预期出现。
- **教训**：验证约束前必须先统一客户端字符集，否则测的是编码问题不是约束问题。
- **出处**：`database/evidence/03-constraints.md` 的"踩坑"一节

### 27. 有一处约束演示是故意改过的，改了什么

- **谁答**：zjx
- **答**：UK1 原本用 `INSERT ... SELECT` 构造重复数据，结果插了 **0 行**，静默通过——看起来"唯一键没生效"。实际是 SELECT 本身返回空。改成复制 `ORDER BY id DESC LIMIT 1` 的真实报名行，才真正触发 `1062`。
- **出处**：同上

---

## 六、备份恢复与复制（4 题）

### 28. binlog 恢复做到什么程度

- **谁答**：zjx
- **答**：三个时间点。删库前 `P1=198` 行 → 插入后 `P2=1183` → 再删 `P3=2356`。用 `mysqlbinlog` 按时间点重放，**200ms** 内 5 行数据 100% 恢复。
- **出处**：`database/evidence/04-binlog-recovery-result.txt`

### 29. ⚠ 重放时遇到什么报错，怎么解决

- **谁答**：zjx
- **答**：`GTID already exists`。因为开启了 GTID 模式，不带 `--skip-gtids` 重放会与库里已有的 GTID 冲突。加 `--skip-gtids` 后正常。
- **区分**：**时间点恢复到本机**用 `--skip-gtids`；**给从库做初始化**用 `--set-gtid-purged=ON`——两者目的相反，不能混。
- **出处**：同上

### 30. ⚠ 你们的 binlog 脚本第一次是静默失败的，怎么回事

- **谁答**：zjx
- **答**：脚本重跑时撞了主键 `999100000000000001`，导致 `P2 == P1`、恢复 0 行，但**退出码是 0**，看起来成功。加了"2.5 清理残留"步骤才修好。
- **教训**：脚本必须校验"实际发生了什么"，不能只看退出码。这类静默失败在答辩现场最致命。
- **出处**：同上，`04-binlog-recovery.md` 的"踩坑"一节

### 31. 主从复制的验证怎么做的

- **谁答**：zjx
- **答**：主库 3306（`server_id=1`），从库 **3308**（`server_id=2`）。`SHOW REPLICA STATUS` 双 `Running`、延迟 0；然后在主库做 INSERT / UPDATE / DELETE 三条路径，逐条确认从库同步。
- **⚠ 端口为什么是 3308**：3307 被 wslrelay 和 com.docker.backend 占用。
- **⚠ 版本差异**：MySQL 9.7.1 里 `SHOW MASTER STATUS` 已废弃，改 `SHOW BINARY LOG STATUS`。
- **出处**：`database/evidence/05-replication-result.txt`

---

## 七、Docker（5 题）

### 32. 两个镜像多大，为什么差这么多

- **谁答**：lqk / zjx
- **答**：`lsp-api:v1` **542MB**，`lsp-web:v1` **75MB**，差 7 倍。后端是 JRE 基础镜像 + Spring Boot 可执行 jar（含 Tomcat、MyBatis-Plus、jjwt、Knife4j）；前端是 `nginx:alpine` + 几 MB 静态资源。
- **关键**：两者都是**多阶段构建**。后端编译期用 `maven:3.9-eclipse-temurin-17` 拉依赖并打包，运行期只 `COPY` jar 到 `eclipse-temurin:17-jre`，最终镜像不含 Maven 仓库与源码。不分层就是 GB 级。
- **出处**：`E-01-image/01-images-list.txt`、`02-images-zjx.txt`

### 33. 构建一开始为什么那么慢

- **谁答**：lqk
- **答**：首次构建 30 分钟没完成，卡在拉基础镜像（约 250KB/s）。写入阿里云 Maven 镜像源后降到 **4 分 09 秒**。
- **出处**：`E-01-image/README.md` 的构建耗时行

### 34. ⚠ 你们怎么证明删了容器数据不丢

- **谁答**：lqk / zjx
- **答**：`docker compose down`（删容器、留具名卷）→ `up -d --build` → 前后 **12 张表逐表行数完全一致**，合计 **132 万行**。binlog 六项参数、5 个触发器、`/api/categories` 6 条分类全部还在。
- **判据**：删的是**容器**不是**具名卷**。`lecture-sign-platform-mysql-data` 保留，重建后数据自然还在。
- **出处**：`E-02-compose/06-volume-rebuild-full.txt`、`02-compose-up.txt`

### 35. compose 的启动顺序是怎么保证的

- **谁答**：lqk
- **答**：`depends_on` + `condition: service_healthy`。日志里能看链条：mysql → healthy → backend → healthy → frontend。没有健康检查的 `depends_on` 只是"启动顺序"，不等"可用"，后端会在 MySQL 还没 ready 时连库失败。
- **出处**：`compose.yaml`；`E-02-compose/02-compose-up.txt`

### 36. `.env` 里的密码会不会进仓库

- **谁答**：zjx
- **答**：不会。`.env` 在 `.gitignore`；K8s 侧用 Secret，模板放 `k8s/templates/02-secret.example.yaml`（值为 `CHANGE_ME`）。**模板刻意放在子目录**——`kubectl apply -f k8s/` 不递归子目录，否则批量 apply 会用 `CHANGE_ME` 覆盖真实 Secret。
- **出处**：`k8s/templates/02-secret.example.yaml` 顶部注释

---

## 八、Kubernetes（7 题）

### 37. 一共用了哪几类 K8s 资源

- **谁答**：zjx
- **答**：**12 类**：Namespace、ConfigMap、Secret、PersistentVolume、PersistentVolumeClaim、Service、Deployment、StatefulSet、Ingress、HPA、PodDisruptionBudget、CronJob，另有 NetworkPolicy。
- **出处**：`E-03-k8s-deploy/10-resource-inventory.txt`

### 38. ⚠ MySQL 为什么用 StatefulSet 而不是 Deployment

- **谁答**：zjx
- **答**：Deployment 的 Pod 名不稳定，重建后可能调度到别的节点、绑到另一个 PVC。StatefulSet 的 Pod 名与卷名都按序号固定（`lecture-sign-platform-mysql-0` / `data-lecture-sign-platform-mysql-0`），删了重建仍挂回同一个卷。PVC 由 `volumeClaimTemplates` 自动生成，**不能再预建**（所以我删掉了原来的 `04-mysql-pvc.yaml`）。
- **实测**：删 `mysql-0` 重建后 12 表 / 10 讲座 / 4 归档 / 14 报名逐项一致。
- **⚠ 加分点**：「4 场已归档」本身就是证据——种子数据里 ARCHIVED 只有 1 条，若挂的是新卷必然对不上。
- **出处**：`E-03-k8s-deploy/19-sts-pod-recreate.txt`

### 39. ⚠ Endpoints 为空怎么定位

- **谁答**：lhg / zjx
- **答**：一条命令——`kubectl -n <ns> get endpoints`。为空说明 Service 的 selector 没选中任何 Pod。接着对比两处：`get svc xxx -o jsonpath='{.spec.selector}'` 与 `get pods --show-labels`。
- **关键判断**：「Pod 全是 Running 但 Endpoints 为空」= 不是应用崩溃，是**人没找对**。所以第一反应**不要** `delete pod` / `rollout restart`，那会破坏"应用本来就没事"这个证据。最小修复是 patch selector 回去，Endpoints 由 EndpointSlice 控制器自动重建，无需重启 Pod。
- **实测**：注入到恢复 **26 秒**。
- **出处**：`E-07-incident/zjx/01-inject-and-symptom.txt`、`02-fix-and-recover.txt`

### 40. ⚠ HPA 为什么有时候显示 `<unknown>`

- **谁答**：zjx
- **答**：三个原因，都踩过。① 没装 metrics-server，HPA 永远拿不到指标；② 被 HPA 管辖的 Pod **没声明 `requests.cpu`**——利用率的分母就是它，缺一个 Pod 整个 HPA 失效；③ 集群里混进了带后端标签但没有 requests 的临时 Pod，也会整组失效。
- **实测扩缩**：**2 → 3 → 4 → 3 → 2**。CPU 峰值 318%/60%，`ScalingLimited: TooManyReplicas` 说明被 `maxReplicas=4` 正确封顶。缩容延迟是因为默认 `stabilizationWindowSeconds=300`。
- **⚠ 另一个坑**：Deployment 清单写死 `replicas: 1` 会和 HPA 抢 `spec.replicas`，每次 apply 把副本打回 1，`get deploy` 长期停在 `1/2`。已移除该字段。
- **出处**：`E-06-hpa/01-hpa-lifecycle.txt`

### 41. ⚠ NetworkPolicy 真的生效吗，怎么证

- **谁答**：zjx
- **答**：策略只是**声明**，生效与否取决于 CNI。本项目用「**同一镜像、只换标签**」的三组对照证：无授权标签 → 连 MySQL **BLOCKED**；换成后端标签 → **CONNECTED**；后端标签连后端自己 → 仍 **BLOCKED**。唯一变量是标签，所以拦截来自策略。
- **⚠ 主动纠正**：项目早期文档写「kindnet 不支持 NetworkPolicy」，**已被实测推翻**（kind 1.36 的 kindnet 已实现）。
- **反向教训**：策略生效过头会拦自己人。Ingress 的 `/api` 直连后端被拦（现象：首页 200、`/api/*` 全挂）、归档 CronJob 连库被拦（Job 永远停在「开始归档」且**无任何报错**）。两处白名单已补齐。
- **出处**：`E-03-k8s-deploy/16-networkpolicy-enforcement.txt`

### 42. ⚠ 发布失败怎么回滚，PDB 又是干什么的

- **谁答**：zjx
- **答**：两问。
  **发布**：v1 → v2 滚动，新 RS 起 4 副本、旧 RS 归零但保留。故意发一个不存在的 `v9`：新 Pod `ErrImagePull → ImagePullBackOff`，**旧 3 副本仍在 Endpoints 里继续服务**；`kubectl rollout undo` 回滚，revision 递增。
  **PDB**：`minAvailable: 1` 只给后端。用 **Eviction API** 实测（注意 `kubectl drain --dry-run=server` 只打印计划、**不执行 PDB 判定**）：允许干扰数 0 → **429 拒绝**；调成 1 → **201 放行**并自动补副本。
  **⚠ 为什么 MySQL 不加 PDB**：单副本 RWO 卷，任何时刻只能一个 Pod 挂载。给它 `minAvailable: 1` 会让「驱逐后可用副本 0 < 1」永久成立，结果是 drain 永远卡住、节点无法维护——不是保护数据，是让运维做不下去。
- **出处**：`E-05-release-rollback/zjx/01-rollout-v2.txt`、`02-bad-release-and-undo.txt`、`E-03-k8s-deploy/14-pdb-eviction.txt`

---

## 九、前端与协作（3 题）

### 43. 前端怎么控制角色可见性

- **谁答**：lhg / lqk
- **答**：路由 `meta.roles` 存**数字码**，与后端 `Role` 枚举的 `code` 一一对应；`router/index.js` 守卫里比对登录用户 role。前端隐藏入口只是体验，**真正的权限在后端**——每个接口都有拦截器与 `requireAdmin()` / `requireOrganizerOrAdmin()`。
- **⚠ 实例**：`GET /checkins` 只给主办方/管理员，因为返回行含他人 `registrationId` 与 `operatorId`，对学生开放就是越权读取。
- **出处**：`frontend/src/router/index.js`；`R-` 9.2 签到节

### 44. ⚠ 雪花 ID 为什么必须转字符串

- **谁答**：zjx
- **答**：雪花 ID 是 19 位，JS 的 `Number.MAX_SAFE_INTEGER` 只有 16 位。不转字符串，前端拿到的 ID **末位会被抹平**，所有按 ID 的请求全部错位。解法是 Jackson 全局配置 `Long → String`，一处配置全局生效。
- **出处**：`common/config/JacksonConfig.java`；`A-0001`（为什么选雪花 ID、以及 19 位带来的序列化约束）

### 45. 三个人怎么保证代码不打架

- **谁答**：三人
- **答**：按**业务域**分，不按技术层分。每人一个 `feat/` 分支，merge 用 `--no-ff`（保留合并痕迹，禁止 squash，否则贡献无法核算）。跨域只走 `port` 接口，不直接动别人的表。
- **⚠ 如实说**：PR 数为 0，实际是本地 `--no-ff` 合并后直接推 `main`。仓库虽有"必须走 PR"的保护规则，操作中被 bypass。分支都在远程，可补开 PR。
- **出处**：`docs/contribution-table.md` 第 3.2 节

---

## 附：三人分工要点（各 3 分钟，见 `docs/contribution-table.md` 第 4 节）

| 成员 | 一句话定位 | 最容易被追问的一题 |
|---|---|---|
| zjx | 用户/讲座域 + `common` 层 + 全部基础设施 + 文档总装 | 第 21、22 题（索引反直觉）、第 38 题（StatefulSet） |
| lhg | 报名与名额限流（并发核心） | 第 15、16 题（三防线、为什么唯一键不够） |
| lqk | 签到核销 + 评价 + 统计（流程终点） | 第 8 题（统计域跨域）、第 39 题（Endpoints） |

## 自测记录（答辩前填）

标 ⚠ 的共 **16 题**，全部过一遍。每题由标注的「谁答」负责，其余两人旁听补漏。

| # | 谁答 | 首答不看稿 | 卡住的点 | 复查后 |
|---|---|---|---|---|
| 4 | lhg | | | |
| 6 | zjx | | | |
| 15 | lhg | | | |
| 20 | zjx | | | |
| 21 | zjx | | | |
| 22 | zjx | | | |
| 26 | zjx | | | |
| 29 | zjx | | | |
| 30 | zjx | | | |
| 34 | lqk | | | |
| 38 | zjx | | | |
| 39 | lhg | | | |
| 40 | zjx | | | |
| 41 | zjx | | | |
| 42 | zjx | | | |
| 44 | zjx | | | |

> 答不上来的，回到「出处」列读原始证据——**不要背结论，要能复算**。
> 特别是第 21、22 题（索引反直觉），说错方向比不知道更糟：
> 深分页省的是**回表次数**，不是扫描行数；加了索引**可能更慢**，这是实测结论。
