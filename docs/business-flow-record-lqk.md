# 业务流操作记录｜lqk 负责章节（签到核销 / 评价 / 统计）

> 用途：`docs/business-flow-record.md` 的第 3 节。三人各写自己那一节，合并时由主笔统格式。
> 每条都要有：**前置 → 操作 → 页面表现 → 接口 → 后端落库结果 → 截图编号**。截图存 `evidence/`，这里只写编号。
> 截图与实跑记录待 M3 后端联调、页面可访问后补齐；下表先固定流程、接口、落库口径与错误码。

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
