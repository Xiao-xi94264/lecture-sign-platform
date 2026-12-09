# 01 索引设计与 SQL 优化 —— 实测证据

| 项 | 值 |
|---|---|
| 采集时间 | 2026-12-09 23:40 ~ 23:50 |
| 采集人 | zjx（组长） |
| 数据库 | MySQL 9.7.1 本机实例（交付用 8.0.40，DDL 全部按 8.0 兼容书写） |
| 库 / 账号 | `LectureSignPlatform` / `lsp` |
| 基准数据量 | `registration` 500,015 · `login_log` 400,010 · `status_log` 200,032 · `checkin_record` 80,008 · `feedback` 60,003 · `sys_user` 50,010 · `lecture` 2,002 · **合计约 132 万行** |
| 复现命令 | `mysql -h 127.0.0.1 -u lsp --database=LectureSignPlatform -N -r < database/evidence/01-index-optimization.sql` |
| 原始输出 | `01-index-optimization-result.txt`（脚本原样输出，未做任何手工编辑） |

## 0. 方法说明（为什么这份证据可信）

1. **用 `EXPLAIN ANALYZE` 而不是 `EXPLAIN`**。`EXPLAIN` 的 `rows` 是优化器的*估算*，答辩时无法证明"真的快"；`ANALYZE` 会真实执行并返回 `actual time` / `actual rows`。
2. **"优化前"用 `IGNORE INDEX` 而不是删索引**。同一份数据、同一时刻、同一连接参数下对比，才排除变量干扰。删了再建，两次测量之间缓冲池状态已不同，数据不可比。
3. **不挑最好看的一次**。下面的耗时是脚本单次执行的原始值，波动 ±10% 属于正常（缓冲池预热程度不同）。结论只依赖**数量级差异**，不依赖毫秒级精度。

## 1. 八条核心 SQL 的优化前后对比

### 场景 1：学生查「我的报名」

业务来源：`GET /registrations/mine`（报名域，lhg）。一个学生 50 万里最多几十行。

```sql
SELECT id, lecture_id, status, applied_at
FROM registration
WHERE user_id = 1003 AND status IN ('REGISTERED','WAITLISTED')
ORDER BY applied_at DESC LIMIT 20;
```

| | 访问方式 | actual rows | actual time |
|---|---|---|---|
| 优化前（IGNORE 全部索引） | `Table scan on registration` | **500,015** | **320 ms** |
| 优化后 | `Index range scan using idx_user_status_applied` | **2** | **0.075 ms** |

**结论**：扫描行数 500,015 → 2，耗时 320 ms → 0.075 ms，约 **4,200 倍**。
`idx_user_status_applied (user_id, status, applied_at)` 的三列顺序恰好匹配「等值 + 等值 + 排序」，`IN` 被优化器拆成两个等值区间（执行计划里可见 `over (user_id=1003 AND status='REGISTERED') OR (user_id=1003 AND status='WAITLISTED')`），排序仍在内存里做但只排 2 行。

### 场景 2：候补队首（报名转正时的第一步）

```sql
SELECT id, user_id, queue_no
FROM registration
WHERE lecture_id = 1000001 AND status = 'WAITLISTED'
ORDER BY queue_no LIMIT 1;
```

| | 访问方式 | actual rows | actual time |
|---|---|---|---|
| 优化前 | `Table scan` + `Sort: queue_no` | 500,015 | **389 ms** |
| 优化后 | `Index lookup using idx_lecture_status_queue (lecture_id, status)`，**无 Sort** | 1 | **0.0496 ms** |

**结论**：约 **7,800 倍**，且 `Extra` 里彻底没有 `Using filesort`。
三列 `(lecture_id, status, queue_no)` 的前两列等值、第三列正好是 `ORDER BY` 字段，取 1 行即停。若把索引写成 `(lecture_id, queue_no, status)`，`queue_no` 在有多个状态时会失效，仍要排序——**列顺序是设计的一部分，不是随便排**。

### 场景 3：讲座列表按分类筛选（P1 新增业务）

```sql
SELECT id, title, start_time
FROM lecture
WHERE category_id = 2104 AND status = 4
ORDER BY start_time DESC LIMIT 20;
```

| | 访问方式 | actual rows | actual time |
|---|---|---|---|
| 优化前 | `Table scan on lecture` | 2,002 | 0.425 ms |
| 优化后 | `Index lookup using idx_category (category_id=2104)` → 338 行 → 回表过滤 `status` | 338 | 0.325 ms |

**结论**：只有 1.3 倍提升，**这张表只有 2,002 行，优化空间本来就有限，如实记录**。
更值得注意的是优化器的选择：候选 `idx_status_start` 能直接给出 1,796 行有序结果（省掉排序），但 `idx_category` 只命中 338 行——**优化器选了"行数少但要排序"的那个**，因为排序 338 行的代价低于多读 1,458 行再回表。这说明"有索引就一定走排序那个"是错的，索引选择看的是成本估算。

设计判断：`category_id` 只有 6 个取值，选择性极低；当前规模不值得为 0.1 ms 再加 `(status, category_id, start_time)` 联合索引。**若数据量涨一个量级，这是第一个要补的索引** —— 这条判断本身比索引更值得答辩时讲。

### 场景 4：单讲座报名名单（主办方看谁报名了）

```sql
SELECT id, user_id, status FROM registration
WHERE lecture_id = 1000001 ORDER BY applied_at DESC LIMIT 20;
```

| | 访问方式 | actual rows | actual time |
|---|---|---|---|
| 优化前 | `Index lookup using uk_lecture_user (lecture_id)` + `Sort: applied_at` | 250（排序 250 行） | 0.234 ms |
| 优化后 | `Index lookup using idx_lecture_applied (lecture_id) (reverse)`，**无 Sort** | 20 | **0.0357 ms** |

**结论**：约 6.5 倍。旧索引 `uk_lecture_user(lecture_id,user_id)` 和 `idx_lecture_status_queue(lecture_id,status,queue_no)` 都以 `lecture_id` 开头，但都不含 `applied_at`，排序只能 filesort；新增 `idx_lecture_applied(lecture_id, applied_at)` 后反向扫描取 20 行即停。

> 本次为此**新增索引** `idx_lecture_applied`，已写入 `database/modules/02_lhg_registration.sql`。
> 建索引实测 1.4 秒（500,015 行，InnoDB 并行索引创建）。

### 场景 5：用户名登录

```sql
SELECT id, username, password, role_code FROM sys_user WHERE username = 'stu2024001';
```

| | 访问方式 | actual rows | actual time |
|---|---|---|---|
| 优化前（IGNORE `uk_username`） | `Table scan on sys_user` | 50,010 | **114 ms** |
| 优化后 | `Rows fetched before execution`（type=`const`） | 1 | **0.0005 ms** |

**结论**：`const` 是 MySQL 最快的访问类型——唯一索引在**优化阶段**就把值算成常量，执行阶段不再访问 B+ 树。登录是系统 QPS 最高的接口，这一条索引是"必须"而不是"优化"。

### 场景 6：讲座到场人数（统计域聚合）

```sql
SELECT COUNT(*) FROM registration
WHERE lecture_id = 1000001 AND status = 'CHECKED_IN';
```

| | 访问方式 | actual rows | actual time |
|---|---|---|---|
| 优化前 | `Table scan` + `Aggregate` | 500,015 | **186 ms** |
| 优化后 | `Covering index lookup using idx_lecture_status_queue` | 0（该讲座无 CHECKED_IN） | **0.0083 ms** |

**结论**：`Using index` / `Covering index` 表示只读索引页、不回表。`COUNT(*)` 只需要行数，二级索引比聚簇索引窄得多，同样的逻辑读能装下更多行——这是"统计类查询加覆盖索引"的标准收益。

### 场景 7：深分页 `OFFSET 400000`（三组对照，结论反直觉）

```sql
-- 7a 现状
SELECT id, user_id, status, applied_at FROM registration
ORDER BY applied_at DESC LIMIT 20 OFFSET 400000;
```

| 方案 | 实际执行 | actual time | 结论 |
|---|---|---|---|
| **7a 现状** | 覆盖索引顺序扫描 500,015 行 → `Sort` 400,020 行 | **540 ms** | 基线 |
| **7b 强制走 `idx_applied_at`** | 反向索引扫描 400,020 行，**每行回表**取 `user_id/status` | **1,154 ms** | **更慢** |
| **7c 延迟关联改写** | 子查询 `SELECT id` 反向扫 400,020 行（纯索引，不回表）→ 再按 20 个 id 点查 | **170 ms** | **快 3.2 倍** |

**三条可讲的结论**：

1. **加索引不必然更快**。7b 加了 `idx_applied_at` 反而慢一倍，因为该索引不含 `user_id/status`，40 万次随机回表比"顺序扫索引 + 内存排序"贵得多。
2. **深分页的瓶颈是回表次数，不是扫描行数**。7c 的行数一行没少（还是 400,020），但把 40 万次回表压成 20 次，于是从 540 ms 降到 170 ms。这就是"延迟关联"真正生效的机制——**不是因为少扫了行，而是因为少回了表**。
3. **根治深分页只能改产品口径**。`OFFSET 400000` 无论怎么改写都要读 40 万条索引项。产品层限制最大页（如 100 页）或改游标翻页，才是收敛方案。

> 这条与常见"深分页优化 = 延迟关联 = 快 10 倍"的模板答案不同。本项目的实测只有 3.2 倍，且另一条路径会变慢——**答辩时按实测讲，比背模板更抗追问**。

### 场景 8：按时间范围查登录日志（审计/风控）

```sql
SELECT id, username, login_time, success FROM login_log
WHERE login_time BETWEEN '2026-10-17 00:00:00' AND '2026-10-17 23:59:59'
ORDER BY login_time DESC LIMIT 50;
```

| | 访问方式 | actual rows | actual time |
|---|---|---|---|
| 优化前（IGNORE 全部索引） | `Table scan` 400,010 行 + `Sort` | 400,010 | **689 ms** |
| 优化后 | `Index range scan using idx_login_time (reverse)` | 2,561（当日真实行数） | **0.864 ms** |

**结论**：约 **797 倍**。`BETWEEN` + `ORDER BY 同字段` 是索引最理想形态：范围定位 + 天然有序，`LIMIT 50` 读到 50 行即停，不需要读满 2,561 行。

> 取值注意：首版脚本选了 `2026-11-01`，当日 0 条数据，两个计划都返回 `rows=0`，**证明不了任何事**。换成 `2026-10-17`（当日 2,561 条）后对比才有意义。这也是一条经验：**验证 SQL 性能必须用有数据的区间**，否则"优化成功"可能只是"查了个空"。

## 2. 汇总表

| # | 场景 | 优化前 | 优化后 | 倍数 | 关键机制 |
|---|---|---|---|---|---|
| 1 | 我的报名 | 320 ms / 500,015 行 | 0.075 ms / 2 行 | ~4,200× | 三列联合索引匹配「等值+等值+排序」 |
| 2 | 候补队首 | 389 ms / 500,015 行 | 0.050 ms / 1 行 | ~7,800× | 索引顺序消除 filesort |
| 3 | 分类筛选 | 0.425 ms / 2,002 行 | 0.325 ms / 338 行 | 1.3× | 小表收益有限；优化器选选择性更高的索引 |
| 4 | 单讲座报名 | 0.234 ms（filesort 250 行） | 0.036 ms（取 20 行即停） | 6.5× | 新增 `idx_lecture_applied` |
| 5 | 用户名登录 | 114 ms / 50,010 行 | 0.0005 ms（const） | — | 唯一索引在优化阶段定位 |
| 6 | 到场人数 | 186 ms / 500,015 行 | 0.008 ms | ~22,000× | 覆盖索引不回表 |
| 7 | 深分页 | 540 ms | 170 ms（延迟关联） | 3.2× | 40 万次回表 → 20 次 |
| 8 | 登录日志时间范围 | 689 ms / 400,010 行 | 0.864 ms / 2,561 行 | ~797× | 范围扫描 + 天然有序 |

## 3. 本次的索引变更

```sql
-- database/modules/02_lhg_registration.sql 追加
KEY `idx_lecture_applied` (`lecture_id`, `applied_at`),   -- 场景 4：消除 filesort
KEY `idx_applied_at` (`applied_at`, `id`),                -- 场景 7c：延迟关联的子查询走纯索引
```

| 索引 | 解决什么 | 代价 |
|---|---|---|
| `idx_lecture_applied` | 单讲座报名名单排序 filesort | 每次报名写入多维护一棵索引树 |
| `idx_applied_at` | 延迟关联子查询只取 id 时不回表 | 同上；且优化器**不会主动选它**（需改写 SQL 或 FORCE INDEX），属于"为特定查询准备"的索引 |

**没有加的索引，以及为什么**：

- `(status, category_id, start_time)`：`lecture` 只有 2,002 行，为 0.1 ms 的差异加索引不划算；数据量涨一个量级再补。
- `registration(status)` 单列：已有 `idx_status_applied(status, applied_at)` 前缀覆盖，再建一个属于冗余索引（会拖慢写入）。
- `sys_user(real_name)` 模糊查询：`LIKE '%x%'` 前导通配符用不上 B+ 树，正解是全文索引或搜索引擎，不是"再建一个索引"。

## 4. 与代码的对应关系

| 场景 | 后端位置 |
|---|---|
| 1 我的报名 | `registration/service/impl/RegistrationServiceImpl#mine` |
| 2 候补队首 | `registration/service/impl/RegistrationServiceImpl` 转正逻辑 |
| 3 分类筛选 | `lecture/service/impl/LectureServiceImpl#page`（`query.getCategoryId()` 分支） |
| 4 单讲座报名 | `registration/controller/RegistrationController` 列表接口 |
| 5 用户名登录 | `auth/service/impl/AuthServiceImpl#login` |
| 6 到场人数 | `stats/mapper/StatsMapper` |
| 7 深分页 | 报名列表分页（`Page.of` + `OFFSET`），是真实的性能隐患，已在答辩材料中如实说明 |
| 8 登录日志 | `login_log` 审计查询（`database/modules/04_zjx_audit_notify.sql`） |
