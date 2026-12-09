# 02 事务与并发控制 —— 实测证据

| 项 | 值 |
|---|---|
| 采集时间 | 2026-12-09 23:47 |
| 采集人 | lhg（业务实现）/ zjx（证据采集） |
| 复现脚本 | `database/evidence/02-transaction-concurrency.sh` |
| 原始输出 | `02-transaction-concurrency-result.txt` |
| 环境 | 后端 8080 运行中 · MySQL 9.7.1 · `registration` 500,015 行 |
| 结论 | 20 个并发抢 5 个名额：**5 个正取 + 15 个候补，零超卖**，四条路径全部验证 |

## A. 应用层并发：20 个学生抢 5 个名额

路径：真实 HTTP 请求 `POST /lectures/{id}/registrations`，20 个不同账号同时发起。

```
20 个请求并发完成，总耗时 894 ms
   成功 REGISTERED = 5
   成功 WAITLISTED = 15
数据库实际分布：
  REGISTERED = 5
  WAITLISTED = 15
```

**三个要点**：

1. **20 个请求全部返回成功**，没有一个是 500 或"名额已满"报错。
   满额后的 15 个人被**自动分流到候补队列**（`queue_no` 1~15），而不是被拒绝——
   这是业务设计，不是技术妥协：学生想听讲座，没座位也应该排队，而不是吃一个错误弹窗。
2. **正取恰好 5 个**，没有出现 6 个或 7 个。
3. **耗时 894 ms**：这是 20 个请求（含 20 次登录 + 20 次报名）的墙钟时间，
   不是数据库耗时。并发本身没有把响应拖长，说明锁等待时间在毫秒级。

### 靠什么做到不超卖

`registration/mapper/RegistrationMapper#countOccupiedForUpdate`：

```sql
SELECT COUNT(*)
  FROM registration
 WHERE lecture_id = #{lectureId}
   AND deleted = 0
   AND status IN ('REGISTERED', 'CHECKED_IN', 'ATTENDED', 'EVALUATED')
 FOR UPDATE
```

- **`FOR UPDATE` 是核心**：它不是普通查询，而是**当前读 + 加锁**。对
  `idx_lecture_status_queue(lecture_id, ...)` 的等值区间加 next-key 锁
  （行锁 + 间隙锁），同一讲座的并发报名被强制串行化。
  没有 `FOR UPDATE` 时，两个事务会各自读到"已有 4 人"，都判定"还有座位"，结果卖出 6 个。
- **必须在外层事务内**：`RegistrationService#register` 上有
  `@Transactional(rollbackFor = Exception.class)`。锁在事务提交/回滚时释放；
  如果不在事务里，语句结束锁就放了，等于没加。这一点写在 Mapper 注释里。
- **占用口径必须唯一**：`REGISTERED / CHECKED_IN / ATTENDED / EVALUATED` 占名额，
  `WAITLISTED / CANCELLED / NO_SHOW / ARCHIVED` 不占。这个口径同时存在于
  Java 的 `RegistrationStatus.isOccupyingSeat()`、Mapper 的 SQL、触发器的 `IF` 判断三处，
  三处必须一致——不一致就会出现"页面显示还有空位，报名却说满了"。

## B. 数据库层兜底：5 轮 × 20 并发直连 INSERT

路径：**绕过应用层**，20 个 mysql 客户端直接 `INSERT`，模拟导入脚本 / 运维手改 / 批量任务。

```
第 1 轮：capacity=5，并发 20，实际落库 REGISTERED = 5
第 2 轮：capacity=5，并发 20，实际落库 REGISTERED = 5
第 3 轮：capacity=5，并发 20，实际落库 REGISTERED = 5
第 4 轮：capacity=5，并发 20，实际落库 REGISTERED = 5
第 5 轮：capacity=5，并发 20，实际落库 REGISTERED = 5
```

另一次带错误捕获的实验显示：**5 条成功、15 条被 `LSP-20002` 拒绝**。
触发器 `trg_registration_capacity_guard`（BEFORE INSERT）在数据库层拦住了。

### 为什么有了应用层还要触发器

**因为应用层不是唯一入口**。任何 `mysql < xxx.sql`、DataGrip 手改、导数脚本、
ETL 任务都不经过 Service，`FOR UPDATE` 那一套完全不生效。触发器的价值是
**"不管谁写，数据库都不允许卖超"**。这是"双保险"，答辩时按这个口径讲：
- 第一道：应用层 `FOR UPDATE` 串行化 + 候补分流（有业务语义，能温和处理）
- 第二道：触发器 `SIGNAL 45000` 硬拒绝（无业务语义，只保证数据不坏）

### 必须如实说明的局限

触发器的判断是 `SELECT COUNT(*)` + `IF v_occupied >= v_capacity`。在
`REPEATABLE READ` 下，触发器内的普通 `SELECT` 读的是**事务快照**，
理论上两个事务可能同时读到"4 人"而都通过。本次 5 轮 × 20 并发**未复现超卖**，
但这**不能证明触发器可以独立防超卖**——它依赖并发窗口够小。

正确表述：**应用层的 `FOR UPDATE` 才是并发正确性的主保障；触发器是兜底，
挡住"非并发但违规"的写入（例如一次性批量导入 1000 条）。**
答辩如果被追问"触发器能否替代 FOR UPDATE"，答案是不能，理由就是快照读。

## C. 事务原子性：回滚 vs 提交

```
--- C1. 事务内插入成功，第二条语句因外键失败 ---
| 事务内（未提交）可见 | 1 |
ERROR 1452 (23000): ... fk_status_log_registration ...
| ROLLBACK 之后可见   | 0 |

--- C2. 对照组：同样的插入，但 COMMIT ---
| COMMIT 之后可见 | 1 |
```

- 事务内插入后立刻查，**能看到自己未提交的数据**（同一事务可见）。
- 第二条语句因外键失败 → `ROLLBACK` → 再查**为 0**，数据完全无痕。
- 对照组只把 `ROLLBACK` 换成 `COMMIT`，结果就是 1。**两组的唯一变量就是提交与否**，
  这才排除"插入本来就没成功"的可能。

### 与 Spring `@Transactional` 的对应

`RegistrationService` 的 7 个写方法都标了 `@Transactional(rollbackFor = Exception.class)`：
`register` / `cancelBySelf` / `markNoShow` / `markNoShowByLecture` / `approve` / `promote` / `promoteFirstWaitlist`。

`rollbackFor = Exception.class` 不能省：Spring 默认只在 **`RuntimeException` 和 `Error`**
时回滚，受检异常（`Exception` 的直接子类）**默认不回滚**。本项目 `BizException`
继承自 `RuntimeException`，所以默认也能回滚；但显式写 `rollbackFor` 是防御性的——
以后谁改成受检异常，不会被静默吞掉。

> **诚实标注**：C 组是 SQL 级机制演示，不是 HTTP 请求实测。本项目没有"事务内先写后失败"
> 的自然业务路径（所有写操作的前置校验都在写之前完成），所以无法用一次 HTTP 调用
> 制造回滚。C 组证明的是 MySQL 事务语义本身，Spring 依赖的正是同一套语义。

## D. 隔离级别：RR 与 RC 的不可重复读

同一讲座（不限名额），会话 A 开事务读两次，中间隔 2 秒；会话 B 在等待期间插入并提交 1 行。

| 隔离级别 | 第一次读 | 第二次读 | 现象 |
|---|---|---|---|
| `REPEATABLE-READ`（MySQL 默认） | 1 | **1** | 两次一致，**不可重复读被阻止** |
| `READ-COMMITTED` | 2 | **3** | 同一事务内两次读到不同结果，**不可重复读** |

**这说明什么**：

- MySQL 默认 RR 下，事务内的普通 `SELECT` 读的是**事务开始时的快照**，
  所以别人提交了也看不见。好处是同一事务内多次读口径一致（比如先算占用数、
  再算候补队列，不会因为中间有人报名而数字打架）。
- RC 下每次 `SELECT` 都取最新已提交版本，所以"同一事务读两次结果不同"。
  这在"检查名额 → 插入报名"之间会造成判断失效——正是超卖的经典成因。
- **本项目不修改默认隔离级别**，依赖 RR 的快照一致性；真正解决并发用的是
  `FOR UPDATE` 的当前读，而不是靠隔离级别。

## 汇总

| 场景 | 手段 | 实测结果 |
|---|---|---|
| 应用层 20 抢 5 | `FOR UPDATE` 串行化 + 候补分流 | 5 正取 + 15 候补，零超卖，894 ms |
| 数据库层 20 并发直连 × 5 轮 | BEFORE INSERT 触发器 `SIGNAL 45000` | 每轮恰好 5 条，15 条被 `LSP-20002` 拒绝 |
| 事务失败 | `ROLLBACK` vs `COMMIT` | 回滚后 0 行 / 提交后 1 行，唯一变量是提交 |
| 隔离级别 | RR vs RC | RR 1→1（阻止不可重复读）；RC 2→3（出现不可重复读） |

## 清理

脚本末尾同时清理三类：A 组按运行时 `LID`（雪花 id 只能运行时知道）、
B/D 组按固定 ID 段、外加按标题兜底。自检三项实测全为 0：

```
压测讲座（按标题）= 0
固定段讲座 = 0
固定段报名 = 0
```

> 第一版脚本只清了固定段，漏了 A 组雪花 id，留下了 3 场讲座 + 60 条报名。
> **测试数据的清理规则必须和"数据是怎么产生的"一一对应**，否则一定会漏。
