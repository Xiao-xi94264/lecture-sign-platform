# 业务流操作记录｜lhg 负责章节（报名 / 候补 / 取消）

> 用途：`docs/business-flow-record.md` 的第 2 节。三人各写自己那一节，合并时由主笔统格式。
> 每条都要有：**操作 → 页面表现 → 后端落库结果 → 截图编号**。截图存 `evidence/`，这里只写编号。

## 2.1 正常报名（有名额）

| 项 | 内容 |
|---|---|
| 前置 | 讲座 2001，容量 30，状态 PUBLISHED，当前已报名 2 人 |
| 操作 | 学生 A 登录 → 讲座详情 → 点击"立即报名" |
| 页面表现 | 按钮进入 loading 后消失，右上角提示"报名成功"，列表页出现该条记录，状态标签为绿色「已报名」 |
| 接口 | `POST /api/lectures/2001/registrations` → `{"code":0,...}` |
| 落库 | `registration` 新增 1 行：status=REGISTERED、queue_no=NULL、applied_at=当前时间 |
| 状态日志 | `status_log` 新增 1 行：from_status=NULL → to_status=REGISTERED，operator_type=USER |
| 截图 | `evidence/flow/2-1-register.png`、`2-1-status-log.png` |

## 2.2 名额已满 → 自动转候补

| 项 | 内容 |
|---|---|
| 前置 | 把讲座 2002 容量改为 1，已有 1 人 REGISTERED |
| 操作 | 学生 B 报名 |
| 页面表现 | 提示"名额已满，已进入候补队列"，状态标签变黄色「候补中」，旁边显示"队号 1（前面还有 0 人）" |
| 接口 | 同一接口，返回 `status=WAITLISTED, queueNo=1` |
| 落库 | 新增 1 行：status=WAITLISTED、queue_no=1、remark="名额已满，进入候补" |
| 演示价值 | 这是"超员限流"的直接证据：容量 1 时 REGISTERED 恒为 1，其他人全部进队列，不会超卖 |
| 截图 | `evidence/flow/2-2-waitlist.png` |

## 2.3 并发抢名额（限流验证，答辩重点）

| 项 | 内容 |
|---|---|
| 前置 | 讲座 2003 容量 5，0 人报名 |
| 操作 | 脚本并发 20 个报名请求（`docs/api-test/registration.http` 第 18 条附脚本） |
| 期望 | REGISTERED 恰好 5 条；WAITLISTED 15 条；候补队号 1~15 无重号 |
| 实现依据 | ①唯一键 `uk_lecture_user` 防重复；②`SELECT COUNT(*) ... FOR UPDATE` 在 lecture_id 上取 next-key 锁，同讲座报名串行化；③状态机条件更新防并发覆盖 |
| 验证 SQL | `SELECT status,COUNT(*) FROM registration WHERE lecture_id=2003 GROUP BY status;` |
| 截图 | `evidence/flow/2-3-concurrency.png`（脚本输出 + SQL 结果同框） |

## 2.4 取消报名 → 候补队首自动转正

| 项 | 内容 |
|---|---|
| 前置 | 讲座 2002：1 人 REGISTERED（学生 A）、候补 3 人（队号 1/2/3，学生 B/C/D） |
| 操作 | 学生 A 在"我的报名"点"取消报名" → 确认 |
| 页面表现 | A 的状态变灰「已取消」；刷新候补管理页，学生 B 从「候补中」变为「已报名」，队号清空，C/D 队号不变 |
| 接口 | `DELETE /api/registrations/{id}` |
| 落库 | A：status=CANCELLED；B：status=REGISTERED、queue_no=NULL |
| 状态日志 | 两条：A 的 REGISTERED→CANCELLED（operator_type=USER）；B 的 WAITLISTED→REGISTERED（operator_type=SYSTEM，remark="名额释放，候补队首自动转正"） |
| 说明 | 取消与补位在<b>同一个事务</b>里，补位失败则取消一起回滚，不会出现"名额凭空少了" |
| 截图 | `evidence/flow/2-4-cancel-promote.png`、`2-4-logs.png` |

## 2.5 未签到取消（异常分支）

| 项 | 内容 |
|---|---|
| 前置 | 讲座 2004 已开始 40 分钟，学生 E 仍是 REGISTERED |
| 操作 | 主讲人在候补管理页点"未签到取消"，填备注后提交 |
| 页面表现 | E 的状态变红「未签到取消」，详情页时间线新增一条 SYSTEM 记录 |
| 接口 | `PATCH /api/registrations/{id}/cancel` |
| 落库 | status=NO_SHOW，remark 记录原因 |
| 说明 | 此时报名已截止，<b>不做候补补位</b>；定时任务 `RegistrationNoShowJob` 复用同一方法，两条入口日志格式一致 |
| 截图 | `evidence/flow/2-5-noshow.png` |

## 2.6 异常路径（必须能演示"被拒绝"）

| 场景 | 期望结果 | 错误码 |
|---|---|---|
| 重复报名同一讲座 | 提示"你已报名该讲座" | 20003 |
| 已错过签到的讲座再报名 | 提示"不能重新报名" | 20003 |
| 取消别人的报名单 | 提示"只能取消自己的报名" | 20006 |
| 对已 NO_SHOW 的单再取消 | 提示"非法状态流转" | 20001 |
| 候补转正但名额已满 | 提示"名额已满，无法转正" | 20005 |
| 学生访问某讲座报名列表 | 提示"仅管理员或主讲人可执行" | 20006 |

截图：`evidence/flow/2-6-error-codes.png`（六张一张图拼好）。