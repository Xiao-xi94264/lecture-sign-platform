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

## 3.1 学生自助签到（签到码核销）

| 项 | 内容 |
|---|---|
| 前置 | 讲座 2001 已开始，学生 u1001 对该讲座有有效报名（状态 REGISTERED），主讲人当场下发签到码 `QC200101` |
| 操作 | 学生在「签到核销」页填写讲座 ID 与签到码，点「提交签到」 |
| 页面表现 | 按钮进入 loading，成功后提示「签到成功」，签到记录列表新增一条，签到时间为当前时间，方式标「自助签到」 |
| 接口 | `POST /api/checkins`，入参 `{ lectureId, checkinCode }` → `{"code":0,...}` |
| 落库 | `checkin_record` 新增 1 行：registration_id、lecture_id、checkin_code、checkin_time=当前时间、checkin_method=1、operator_id=NULL |
| 状态推进 | 报名单状态由报名域状态机推进为 CHECKED_IN；lqk 不直接 `update registration set status` |
| 截图 | `evidence/flow/3-1-self-checkin.png`、`3-1-record-list.png`（待补） |

## 3.2 主讲人 / 管理员批量核销

| 项 | 内容 |
|---|---|
| 前置 | 讲座 2006 进行中，多条报名记录待核销；当前登录人为主办方或管理员 |
| 操作 | 在「批量核销」区填写讲座 ID，粘贴报名记录 ID（逗号分隔），点「批量签到」 |
| 页面表现 | 成功后提示「批量核销完成」，列表刷新；非法条目计入失败明细，不影响其余成功条目 |
| 接口 | `POST /api/checkins/batch`，入参 `{ lectureId, registrationIds: [...] }` |
| 落库 | 每条成功报名单对应新增 1 行 `checkin_record`，checkin_method=3，operator_id=当前登录人 |
| 权限 | 非管理端角色调用应被后端拦截（403 / FORBIDDEN），前端按钮仅管理端可见 |
| 截图 | `evidence/flow/3-2-batch-checkin.png`（待补） |

## 3.3 签到记录查看与标记已听讲

| 项 | 内容 |
|---|---|
| 前置 | 已存在签到记录；讲座已结束 |
| 操作 | 在签到记录列表按讲座 / 学生筛选；主讲人对已签到记录执行「标记听讲」 |
| 页面表现 | 列表分页展示报名记录、讲座、学生、签到时间、签到方式、核销人；标记后报名单状态推进为 ATTENDED |
| 接口 | `GET /api/checkins`（分页，入参 `lectureId? / userId? / page / pageSize`）；`PATCH /api/registrations/{id}/attended` |
| 落库 | 记录查询只读 `checkin_record`；听讲状态推进走报名域状态机，写 `status_log` |
| 截图 | `evidence/flow/3-3-checkin-page.png`（待补） |

## 3.4 提交讲座评价

| 项 | 内容 |
|---|---|
| 前置 | 报名单状态为 ATTENDED（已听讲），尚未评价；讲座 2003 |
| 操作 | 在讲座详情评价区选择评分（1~5）、填写评语（可空，≤500 字），可选匿名后提交 |
| 页面表现 | 成功后提示「评价成功」；匿名评价在列表不展示评价人昵称 |
| 接口 | `POST /api/feedbacks`，入参 `{ registrationId, score, content?, anonymous }` |
| 落库 | `feedback` 新增 1 行：registration_id、lecture_id、score、content、anonymous、create_time；唯一键 `(registration_id, deleted)` 保证一单一条 |
| 状态推进 | 报名单状态由状态机推进为 EVALUATED（已评价） |
| 截图 | `evidence/flow/3-4-feedback-submit.png`、`3-4-feedback-list.png`（待补） |

## 3.5 统计总览与到场率

| 项 | 内容 |
|---|---|
| 前置 | 已有报名、签到、评价数据；可按日期范围筛选 |
| 操作 | 进入「数据统计」页查看顶部指标卡与各讲座到场率柱状图，可按日期范围刷新；也可输入讲座 ID 查询单场统计 |
| 页面表现 | 总览卡片展示讲座总数、有效报名、签到人数、评价总数、平均到场率、平均评分；柱状图按讲座展示到场率；单场卡片展示报名数、签到数、到场率、评价数、平均评分 |
| 接口 | `GET /api/stats/overview?startDate&endDate`、`GET /api/stats/attendance-rate?startDate&endDate`、`GET /api/stats/lectures/{id}` |
| 口径 | 到场率 = 签到人数 / 有效报名人数（剔除候补、已取消、未签到取消、已归档）；分母为 0 返回 0；均分保留一位小数，到场率两位小数 |
| 截图 | `evidence/flow/3-5-stats-overview.png`、`3-5-attendance-rate-chart.png`（待补） |

## 3.6 异常路径（必须能演示「被拒绝」）

| 场景 | 期望结果 | 错误码 |
|---|---|---|
| 签到码无效或不匹配 | 提示「签到码无效」 | 30001 |
| 同一报名记录重复签到 | 提示「该讲座你已经签到过了」 | 30002 |
| 不在签到时间范围内 | 提示「不在签到时间范围内」 | 30003 |
| 未报名该讲座就签到 | 提示「你还没有报名该讲座」 | 30004 |
| 重复提交同一讲座评价 | 提示「你已经评价过该讲座」 | 31001 |
| 未听讲就评价 | 提示「听完讲座后才能评价」 | 31002 |
| 评分超出 1~5 | 提示「评分必须在 1-5 之间」 | 31003 |
| 统计起止日期倒置 | 提示「统计时间范围不合法」 | 32001 |
| 未登录访问签到 / 评价 / 统计接口 | 401，清登录态并跳登录 | 40003 |
| 学生调用批量核销 | 403，提示无权限 | 40004 |
| 评价非本人的报名单 | 403，提示无权限 | 40004 |

截图：`evidence/flow/3-6-error-codes.png`（待补，异常用例与 `docs/api-test/` 下三个 `.http` 一一对应）。