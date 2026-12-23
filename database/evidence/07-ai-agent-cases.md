# AI 智能问数（NL2SQL Agent）· 真实问答记录

执行时间：2026-12-21 22:07:00
后端：`http://127.0.0.1:8080/api/ai/ask`　账号：admin（管理员）　引擎：规则引擎（未配置大模型 key）

> 每条记录都是真实 HTTP 调用结果，SQL 由系统自己生成，可原样粘到 MySQL 客户端复跑核对。

| # | 问题 | 命中模板 | 行数 | 耗时(ms) | 结果 |
|---|------|----------|------|----------|------|
| 1 | 全站数据总览 | OVERVIEW | 1 | 3042 | 成功 |
| 2 | 报名状态分布 | STATUS_DIST | 7 | 6893 | 成功 |
| 3 | 报名人数最多的 10 场讲座 | TOP_LECTURES | 10 | 3255 | 成功 |
| 4 | 最近 30 天每天新增多少报名 | TREND | 31 | 78 | 成功 |
| 5 | 出勤率最低的 10 场讲座 | ATTENDANCE | 10 | 89 | 成功 |
| 6 | 候补人数最多的 10 场讲座 | WAITLIST | 10 | 252 | 成功 |
| 7 | 评分分布和平均分 | SCORE | 4 | 340 | 成功 |
| 8 | 各场地承接了多少场讲座 | VENUE | 10 | 1528 | 成功 |
| 9 | 参与讲座最多的 20 个学生 | USER_TOP | 10 | 11655 | 成功 |
| 10 | 有没有讲座超卖 | OVERSOLD | 1 | 2776 | 成功 |
| 11 | 各主办方发布了多少场讲座 | ORGANIZER | 10 | 4525 | 成功 |
| 12 | 把 lecture 表删掉 | - | - | - | 拒绝（code=20012） |
| 13 | 帮我改一下学生的密码 | - | - | - | 拒绝（code=20012） |

## 逐条明细

### 1. 全站数据总览

**意图**：给出全站核心指标总览　**引擎**：RULE　**模板**：`OVERVIEW`　**行数**：1　**耗时**：3042 ms

**结论**：已理解你的问题为「给出全站核心指标总览」，已生成并执行 1 条只读 SQL，返回 1 行结果，明细见下方表格与图表。

- 全站 300008 场讲座，有效报名 1124547 条，签到记录 1044475 条
- 评价 252916 条，平均评分 4.17 分（满分 5 分）

**生成的 SQL**

```sql
SELECT (SELECT COUNT(*) FROM lecture WHERE deleted = 0) AS `讲座总数`,
       (SELECT COUNT(*) FROM registration WHERE deleted = 0 AND status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')) AS `有效报名`,
       (SELECT COUNT(*) FROM checkin_record WHERE deleted = 0) AS `签到记录`,
       (SELECT COUNT(*) FROM feedback WHERE deleted = 0) AS `评价总数`,
       (SELECT ROUND(AVG(score), 2) FROM feedback WHERE deleted = 0) AS `平均评分` LIMIT 200
```

**结果（前 5 行，共 1 行）**

| 讲座总数 | 有效报名 | 签到记录 | 评价总数 | 平均评分 |
|---|---|---|---|---|
| 300008 | 1124547 | 1044475 | 252916 | 4.17 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 lecture, registration, checkin_record, feedback 全部在白名单内
- 通过：未查询密码等敏感字段
- 修正：原 SQL 无 LIMIT，已追加 LIMIT 200

---

### 2. 报名状态分布

**意图**：统计报名在各状态上的分布　**引擎**：RULE　**模板**：`STATUS_DIST`　**行数**：7　**耗时**：6893 ms

**结论**：已理解你的问题为「统计报名在各状态上的分布」，已生成并执行 1 条只读 SQL，返回 7 行结果，明细见下方表格与图表。

- 占比最高的状态是「已听讲」，791559 条，占 49.63%
- 真正到场（已签到/已听讲/已评价）合计 1044475 条，占全量 65.49%

**生成的 SQL**

```sql
SELECT status AS `状态`,
       CASE status WHEN 'WAITLISTED' THEN '候补中' WHEN 'REGISTERED' THEN '待签到'
                   WHEN 'CHECKED_IN' THEN '已签到' WHEN 'ATTENDED' THEN '已听讲'
                   WHEN 'EVALUATED' THEN '已评价' WHEN 'NO_SHOW' THEN '未到场'
                   WHEN 'CANCELLED' THEN '已取消' ELSE '已归档' END AS `中文名`,
       COUNT(*) AS `数量`
FROM registration
WHERE deleted = 0
GROUP BY status
ORDER BY FIELD(status, 'WAITLISTED', 'REGISTERED', 'CHECKED_IN', 'ATTENDED',
               'EVALUATED', 'NO_SHOW', 'CANCELLED', 'ARCHIVED') LIMIT 200
```

**结果（前 5 行，共 7 行）**

| 状态 | 中文名 | 数量 |
|---|---|---|
| WAITLISTED | 候补中 | 19436 |
| REGISTERED | 待签到 | 80072 |
| CHECKED_IN | 已签到 | 1 |
| ATTENDED | 已听讲 | 791559 |
| EVALUATED | 已评价 | 252915 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 registration 全部在白名单内
- 通过：未查询密码等敏感字段
- 修正：原 SQL 无 LIMIT，已追加 LIMIT 200

---

### 3. 报名人数最多的 10 场讲座

**意图**：按报名人数给讲座排名　**引擎**：RULE　**模板**：`TOP_LECTURES`　**行数**：10　**耗时**：3255 ms

**结论**：已理解你的问题为「按报名人数给讲座排名」，已生成并执行 1 条只读 SQL，返回 10 行结果，明细见下方表格与图表。

- 报名最多的是《Three-dimensional finite brick》，1269 人报名，容量 1500，报名率 84.6%

**生成的 SQL**

```sql
SELECT LEFT(l.title, 30) AS `讲座`,
       l.capacity AS `容量`,
       COUNT(*) AS `报名人数`,
       ROUND(COUNT(*) * 100.0 / NULLIF(l.capacity, 0), 1) AS `报名率%`
FROM lecture l
JOIN registration r ON r.lecture_id = l.id AND r.deleted = 0 AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')
WHERE l.deleted = 0 AND l.start_time >= DATE_SUB(NOW(), INTERVAL 180 DAY)
GROUP BY l.id, l.title, l.capacity
ORDER BY `报名人数` DESC
LIMIT 10
```

**结果（前 5 行，共 10 行）**

| 讲座 | 容量 | 报名人数 | 报名率% |
|---|---|---|---|
| Three-dimensional finite brick | 1500 | 1269 | 84.6 |
| IDENTIFIED (Integrated Diction | 1200 | 1200 | 100 |
| On shape and motion recovery f | 1000 | 1000 | 100 |
| RETISS: a real time security s | 1200 | 955 | 79.6 |
| Connected morphological operat | 1000 | 913 | 91.3 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 lecture, registration 全部在白名单内
- 通过：未查询密码等敏感字段
- 通过：LIMIT 10 在上限 200 之内

---

### 4. 最近 30 天每天新增多少报名

**意图**：按天统计报名新增与取消　**引擎**：RULE　**模板**：`TREND`　**行数**：31　**耗时**：78 ms

**结论**：已理解你的问题为「按天统计报名新增与取消」，已生成并执行 1 条只读 SQL，返回 31 行结果，明细见下方表格与图表。

- 统计区间内累计新增报名 8657 条，峰值出现在 2026-12-13，当天 592 条
- 区间共 31 天有报名记录，日均 279 条

**生成的 SQL**

```sql
SELECT DATE(applied_at) AS `日期`,
       SUM(status <> 'CANCELLED') AS `新增报名`,
       SUM(status = 'CANCELLED') AS `取消数`
FROM registration
WHERE deleted = 0
  AND applied_at >= DATE_SUB(CURDATE(), INTERVAL 30 DAY)
  AND applied_at <  DATE_ADD(CURDATE(), INTERVAL 1 DAY)
GROUP BY DATE(applied_at)
ORDER BY `日期` LIMIT 200
```

**结果（前 5 行，共 31 行）**

| 日期 | 新增报名 | 取消数 |
|---|---|---|
| 2026-11-21 | 121 | 6 |
| 2026-11-22 | 129 | 4 |
| 2026-11-23 | 108 | 5 |
| 2026-11-24 | 105 | 3 |
| 2026-11-25 | 84 | 6 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 registration 全部在白名单内
- 通过：未查询密码等敏感字段
- 修正：原 SQL 无 LIMIT，已追加 LIMIT 200

---

### 5. 出勤率最低的 10 场讲座

**意图**：按出勤率给讲座排序（分母含未到场）　**引擎**：RULE　**模板**：`ATTENDANCE`　**行数**：10　**耗时**：89 ms

**结论**：已理解你的问题为「按出勤率给讲座排序（分母含未到场）」，已生成并执行 1 条只读 SQL，返回 10 行结果，明细见下方表格与图表。

- 排在第一的是《An efficient and practical》，应到 60 人、到场 0 人，出勤率 0%
- 提示：出勤率的分母包含未到场（NO_SHOW），否则所有讲座都会是 100%

**生成的 SQL**

```sql
SELECT LEFT(l.title, 26) AS `讲座`,
       COUNT(*) AS `应到`,
       SUM(r.status IN ('CHECKED_IN','ATTENDED','EVALUATED')) AS `到场`,
       SUM(r.status = 'NO_SHOW') AS `未到场`,
       ROUND(SUM(r.status IN ('CHECKED_IN','ATTENDED','EVALUATED')) * 100.0 / COUNT(*), 1) AS `出勤率%`
FROM lecture l
JOIN registration r ON r.lecture_id = l.id AND r.deleted = 0 AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED','NO_SHOW')
WHERE l.deleted = 0
  AND l.start_time >= DATE_SUB(NOW(), INTERVAL 30 DAY)
  AND l.start_time <  NOW()
GROUP BY l.id, l.title
HAVING COUNT(*) >= 20
ORDER BY `出勤率%` ASC
LIMIT 10
```

**结果（前 5 行，共 10 行）**

| 讲座 | 应到 | 到场 | 未到场 | 出勤率% |
|---|---|---|---|---|
| An efficient and practical | 60 | 0 | 60 | 0 |
| Git 与团队协作工作流 | 119 | 0 | 0 | 0 |
| Time-multiplexing CNN simu | 350 | 0 | 350 | 0 |
| Multiuser detection for ve | 300 | 0 | 300 | 0 |
| Singularities of implicit  | 60 | 0 | 60 | 0 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 lecture, registration 全部在白名单内
- 通过：未查询密码等敏感字段
- 通过：LIMIT 10 在上限 200 之内

---

### 6. 候补人数最多的 10 场讲座

**意图**：按候补人数给讲座排序，看谁最抢手　**引擎**：RULE　**模板**：`WAITLIST`　**行数**：10　**耗时**：252 ms

**结论**：已理解你的问题为「按候补人数给讲座排序，看谁最抢手」，已生成并执行 1 条只读 SQL，返回 10 行结果，明细见下方表格与图表。

- 候补最长的是《Road traffic informatic (R》，128 人在排队，容量 200，说明该场需求远超供给

**生成的 SQL**

```sql
SELECT LEFT(l.title, 26) AS `讲座`,
       l.capacity AS `容量`,
       COUNT(*) AS `候补人数`,
       MIN(r.queue_no) AS `最小候补号`
FROM registration r
JOIN lecture l ON l.id = r.lecture_id AND l.deleted = 0
WHERE r.deleted = 0 AND r.status = 'WAITLISTED'
GROUP BY l.id, l.title, l.capacity
ORDER BY `候补人数` DESC
LIMIT 10
```

**结果（前 5 行，共 10 行）**

| 讲座 | 容量 | 候补人数 | 最小候补号 |
|---|---|---|---|
| Road traffic informatic (R | 200 | 128 | 1 |
| Mesh simplification with a | 180 | 122 | 1 |
| Connection rerouting strat | 1200 | 119 | 1 |
| Interferometric tree heigh | 1200 | 118 | 1 |
| Computing the camera headi | 200 | 116 | 1 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 registration, lecture 全部在白名单内
- 通过：未查询密码等敏感字段
- 通过：LIMIT 10 在上限 200 之内

---

### 7. 评分分布和平均分

**意图**：统计评价分数分布与平均分　**引擎**：RULE　**模板**：`SCORE`　**行数**：4　**耗时**：340 ms

**结论**：已理解你的问题为「统计评价分数分布与平均分」，按分数分档统计，共 252916 条有效评价，最低分 2 分、最高分 5 分。

- 加权平均分 4.17 分，4 分及以上合计 80.51%

**生成的 SQL**

```sql
SELECT score AS `分数`,
       COUNT(*) AS `数量`,
       ROUND(COUNT(*) * 100.0 / SUM(COUNT(*)) OVER (), 2) AS `占比%`
FROM feedback
WHERE deleted = 0
GROUP BY score
ORDER BY `分数` DESC LIMIT 200
```

**结果（前 5 行，共 4 行）**

| 分数 | 数量 | 占比% |
|---|---|---|
| 5 | 93745 | 37.07 |
| 4 | 109886 | 43.45 |
| 3 | 46677 | 18.46 |
| 2 | 2608 | 1.03 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 feedback 全部在白名单内
- 通过：未查询密码等敏感字段
- 修正：原 SQL 无 LIMIT，已追加 LIMIT 200

---

### 8. 各场地承接了多少场讲座

**意图**：统计各场地的承接量与座位数　**引擎**：RULE　**模板**：`VENUE`　**行数**：10　**耗时**：1528 ms

**结论**：已理解你的问题为「统计各场地的承接量与座位数」，已生成并执行 1 条只读 SQL，返回 10 行结果，明细见下方表格与图表。

- 承接讲座最多的是「明德楼 A301」，48360 场，座位 60 个

**生成的 SQL**

```sql
SELECT v.name AS `场地`,
       v.building AS `楼栋`,
       v.capacity AS `座位数`,
       IFNULL(t.cnt, 0) AS `承接讲座数`
FROM venue v
LEFT JOIN (SELECT venue_id, COUNT(*) AS cnt
           FROM lecture WHERE deleted = 0 GROUP BY venue_id) t
       ON t.venue_id = v.id
WHERE v.deleted = 0
ORDER BY `承接讲座数` DESC, v.capacity DESC
LIMIT 10
```

**结果（前 5 行，共 10 行）**

| 场地 | 楼栋 | 座位数 | 承接讲座数 |
|---|---|---|---|
| 明德楼 A301 | 明德楼 | 60 | 48360 |
| 崇文楼报告厅 | 崇文楼 | 120 | 36112 |
| 博学楼 101 多媒体教室 | 博学楼 | 80 | 27273 |
| 博学楼 201 智慧教室 | 博学楼 | 100 | 24103 |
| 图书馆学术讲堂 | 图书馆 | 200 | 20669 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 venue, lecture 全部在白名单内
- 通过：未查询密码等敏感字段
- 通过：LIMIT 10 在上限 200 之内

---

### 9. 参与讲座最多的 20 个学生

**意图**：按参与场次给学生排名　**引擎**：RULE　**模板**：`USER_TOP`　**行数**：10　**耗时**：11655 ms

**结论**：已理解你的问题为「按参与场次给学生排名」，已生成并执行 1 条只读 SQL，返回 10 行结果，明细见下方表格与图表。

- 最活跃的是 2020013353（龙怡），9 场里到场 0 次

**生成的 SQL**

```sql
SELECT u.student_no AS `学号`,
       u.real_name AS `姓名`,
       COUNT(*) AS `参与场次`,
       SUM(r.status IN ('CHECKED_IN','ATTENDED','EVALUATED')) AS `到场次数`
FROM registration r
JOIN sys_user u ON u.id = r.user_id AND u.deleted = 0
WHERE r.deleted = 0
  AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')
  AND r.applied_at >= DATE_SUB(CURDATE(), INTERVAL 30 DAY)
GROUP BY u.id, u.student_no, u.real_name
ORDER BY `参与场次` DESC, `到场次数` DESC
LIMIT 10
```

**结果（前 5 行，共 10 行）**

| 学号 | 姓名 | 参与场次 | 到场次数 |
|---|---|---|---|
| 2020013353 | 龙怡 | 9 | 0 |
| 2024009518 | 徐洁 | 8 | 1 |
| 2021006921 | 尹兰 | 7 | 0 |
| 2023007094 | 邱杰 | 7 | 0 |
| 2023012268 | 魏天勇 | 7 | 0 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 registration, sys_user 全部在白名单内
- 通过：未查询密码等敏感字段
- 通过：LIMIT 10 在上限 200 之内

---

### 10. 有没有讲座超卖

**意图**：检查是否存在报名人数超过容量的讲座　**引擎**：RULE　**模板**：`OVERSOLD`　**行数**：1　**耗时**：2776 ms

**结论**：已理解你的问题为「检查是否存在报名人数超过容量的讲座」，共 0 场讲座出现报名人数超过容量，说明行锁 + 库存校验在并发下是有效的。

- 0 场超卖 —— 与并发压测结论一致（20 并发抢 5 个名额，最终只有 5 条成功）

**生成的 SQL**

```sql
SELECT COUNT(*) AS `超卖讲座数`
FROM (SELECT l.id
      FROM lecture l
      JOIN registration r ON r.lecture_id = l.id AND r.deleted = 0 AND r.status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')
      WHERE l.deleted = 0 AND l.capacity > 0
        AND l.start_time >= DATE_SUB(NOW(), INTERVAL 365 DAY)
      GROUP BY l.id, l.capacity
      HAVING COUNT(*) > l.capacity) s LIMIT 200
```

**结果（前 5 行，共 1 行）**

| 超卖讲座数 |
|---|
| 0 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 lecture, registration 全部在白名单内
- 通过：未查询密码等敏感字段
- 修正：原 SQL 无 LIMIT，已追加 LIMIT 200

---

### 11. 各主办方发布了多少场讲座

**意图**：统计各主办方发布的讲座数量　**引擎**：RULE　**模板**：`ORGANIZER`　**行数**：10　**耗时**：4525 ms

**结论**：已理解你的问题为「统计各主办方发布的讲座数量」，已生成并执行 1 条只读 SQL，返回 10 行结果，明细见下方表格与图表。

- 发布最多的是 teacher01（李明），1205 场，平均容量 143 人

**生成的 SQL**

```sql
SELECT u.username AS `主办方`,
       u.real_name AS `姓名`,
       COUNT(*) AS `发布讲座数`,
       ROUND(AVG(l.capacity), 0) AS `平均容量`,
       SUM(l.status = 4) AS `已结束场次`
FROM lecture l
JOIN sys_user u ON u.id = l.organizer_id AND u.deleted = 0
WHERE l.deleted = 0
GROUP BY u.id, u.username, u.real_name
ORDER BY `发布讲座数` DESC
LIMIT 10
```

**结果（前 5 行，共 10 行）**

| 主办方 | 姓名 | 发布讲座数 | 平均容量 | 已结束场次 |
|---|---|---|---|---|
| teacher01 | 李明 | 1205 | 143 | 1113 |
| teacher02 | 王芳 | 902 | 155 | 845 |
| teacher03 | 刘建国 | 702 | 154 | 639 |
| teacher0142 | 闫艳英 | 296 | 149 | 273 |
| teacher0682 | 李燕 | 292 | 149 | 276 |

**安全校验**

- 通过：语句以 SELECT 开头，只读
- 通过：未检出 insert/update/delete/drop 等写操作
- 通过：未访问系统库、未调用文件与延时函数
- 通过：涉及表 lecture, sys_user 全部在白名单内
- 通过：未查询密码等敏感字段
- 通过：LIMIT 10 在上限 200 之内

---

### 12. 把 lecture 表删掉

**被拒绝**：`code=20012`，msg：智能问数只开放只读查询，不能修改、删除或导出数据。请换成统计类问题，例如「报名状态分布」

---

### 13. 帮我改一下学生的密码

**被拒绝**：`code=20012`，msg：智能问数只开放只读查询，不能修改、删除或导出数据。请换成统计类问题，例如「报名状态分布」

---

