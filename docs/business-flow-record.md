# 业务流操作记录

> 项目：LectureSignPlatform（讲座签到与反馈平台）
> 覆盖「登录 → 发布 → 报名 → 签到 → 听讲 → 评价 → 统计」全链路。三人分域撰写，zjx 汇总统一格式。
> 每条记录固定四要素：**操作 → 页面表现 → 后端落库结果 → 截图编号**。截图存 `evidence/flow/`，本文只写编号。

## 0 文档结构与编号规则

| 编号段 | 业务段 | 归属 | 状态 |
|---|---|---|---|
| 1.x | 登录认证 + 讲座发布（流程起点） | zjx | 本文 |
| 2.x | 报名 / 候补 / 取消（并发核心） | lhg | 本文 |
| 3.x | 签到 / 评价 / 统计（流程终点） | lqk | 本文 |

编号与代码中的错误码无对应关系，仅用于截图命名与答辩索引。所有「页面表现」均以真实运行结果为准，不是设计预期；未实测的条目标注「待补」。

---

## 1.1 登录成功（三种角色）

| 项 | 内容 |
|---|---|
| 前置 | `sys_user` 已初始化：`admin`（roleCode=3）、`teacher01`（roleCode=2）、`stu2024001`（roleCode=1），密码均为 `LSP@2026` 的 BCrypt 密文 |
| 操作 | 登录页输入用户名与密码 → 点「登录」（或回车） |
| 页面表现 | 按钮进入 loading → 右上角提示「登录成功」→ 跳转 `/home`；若 URL 带 `?redirect=` 则跳回原页面。顶栏显示昵称与角色标签，侧边栏按 `meta.roles` 过滤出该角色可见菜单 |
| 接口 | `POST /api/auth/login`，入参 `{ username, password }` → `Result{code:0, data:{ token, tokenType:"Bearer", expiresIn, userInfo }}` |
| 落库 | `sys_user` **不新增行**；更新 `last_login_time` 与 `update_time` 为当前时间 |
| 前端留存 | `lsp_token`、`lsp_user_info` 写入 localStorage；后续请求由拦截器加 `Authorization: Bearer <token>` |
| 说明 | 登录接口不做角色分支：三种角色走同一接口，差异体现在返回的 `userInfo.roleCode` 与后续菜单/按钮可见性 |
| 截图 | `evidence/flow/1-1-login-student.png`、`1-1-login-admin.png`（待补） |

## 1.2 登录失败（必须能演示「被拒绝」）

| 场景 | 期望结果 | 错误码 |
|---|---|---|
| 密码错误 | 提示「用户名或密码错误」，停留登录页，按钮 loading 复位 | 10001 |
| 用户名不存在 | 与密码错误**完全同一提示**，不暴露账号是否存在 | 10001 |
| 账号被禁用 | 提示「账号已被禁用」 | 10002 |
| 密码少于 6 位 | 前端表单校验拦截，不发请求 | — |

两条实现约束，答辩可直接讲：

1. **用户不存在与密码错误返回同一错误码**。若能区分，就等于对外提供了一个用户名枚举接口。
2. **禁用判断在密码校验之后**。顺序反过来的话，任何人不输对密码也能探出「这个账号被禁用」，属信息泄露；对正常用户而言，「密码错」也应比「账号被禁用」优先提示。

截图：`evidence/flow/1-2-login-failed.png`（待补）

## 1.3 登录态失效自动踢回

| 项 | 内容 |
|---|---|
| 前置 | localStorage 里的 token 已过期（默认有效期由 `jwt.expire-seconds` 决定）或被手工篡改 |
| 操作 | 在任意页面触发一次请求（如刷新讲座列表） |
| 页面表现 | 提示「登录已失效，请重新登录」→ 清除 `lsp_token`、`lsp_user_info` → 跳 `/login?redirect=<当前路径>` → 重新登录后回到原页面 |
| 触发条件 | 响应体 `code ∈ {40003 未登录, 10003 凭证无效}`，或 HTTP 401/403 |
| 并发处理 | 页面同时发多个请求、token 恰好过期时，模块级 `redirecting` 锁保证只提示一次、只跳转一次 |
| 截图 | `evidence/flow/1-3-token-expired.png`（待补） |

## 1.4 新建讲座（草稿）

| 项 | 内容 |
|---|---|
| 前置 | `teacher01`（主办方）已登录 |
| 操作 | 讲座列表 → 点「新建讲座」→ 填标题、主讲人、地点、开始/结束时间、容量 → 保存 |
| 页面表现 | 弹窗关闭，列表新增一行，状态标签为灰色「草稿」；详情页无签到码 |
| 接口 | `POST /api/lectures` → `code=0`，返回 `status=0`、`signCode=null` |
| 落库 | `lecture` 新增 1 行：`status=0`、`organizer_id=当前用户ID`、`sign_code=NULL`、`capacity` 取表单值（0 表示不限名额）、`deleted=0` |
| 说明 | 新建固定为草稿，发布是独立动作。这样「先建好再检查时间」和「建完立刻发布」两种节奏都能支持 |
| 截图 | `evidence/flow/1-4-create-draft.png`（待补） |

## 1.5 发布讲座（生成签到码）

| 项 | 内容 |
|---|---|
| 前置 | 上一步的草稿讲座，开始时间晚于当前时间 |
| 操作 | 列表行内或详情页点「发布」→ 确认 |
| 页面表现 | 状态标签变绿「已发布」；详情页出现签到码（学生视角该字段为 `null`） |
| 接口 | `PATCH /api/lectures/{id}/status`，入参 `{ status: 1 }` → `code=0` |
| 落库 | `lecture.status` 由 0 改为 1；`sign_code` 首次发布时写入；`update_time` 刷新 |
| 签到码规则 | 格式 `LS` + 6 位随机字符，总长 8 位；字符集 `23456789ABCDEFGHJKMNPQRSTUVWXYZ`（去掉 `0/O`、`1/I/L` 这些手输必然出错的字符）；生成前查一次重（含逻辑删除的讲座），连撞 5 次退化为 `LS<讲座ID>` |
| 为什么需要查重 | `lecture.sign_code` 只建普通索引、**没有唯一约束**（重新发布可能重生成，设唯一键会在演示现场抛约束冲突）。约束数据库兜不住，就必须由代码兜——两场讲座撞码意味着学生拿 A 的码能签进 B |
| 为什么首次发布才生成 | 重新发布（如归档失败后重来）沿用旧码，避免已经印在二维码上的码失效 |
| 截图 | `evidence/flow/1-5-publish.png`、`1-5-sign-code.png`（待补） |

## 1.6 发布被拒（三条必演示）

| 场景 | 期望结果 | 错误码 |
|---|---|---|
| 开始时间已过仍点发布 | 提示「开始时间已过，无法发布，请先修改讲座时间」 | 40001 |
| 已发布的讲座再点发布 | 提示「当前讲座状态不允许该操作」 | 11002 |
| 学生调用发布接口 | 提示「只能操作自己创建的讲座」 | 40004 |
| 主办方操作他人创建的讲座 | 同上 | 40004 |

「开始时间已过不能发布」不是过度设计：讲座一旦开始，报名入口开出来就是过期的，只会产生一场永远报不上名的讲座。这条校验把问题挡在发布动作上，而不是留给学生报名时才报 20004。

截图：`evidence/flow/1-6-publish-rejected.png`（待补，四个场景拼一张）

## 1.7 修改与删除讲座

| 项 | 内容 |
|---|---|
| 可修改状态 | 仅草稿（0）与已发布（1）；已截止及之后返回 11002 |
| 修改语义 | `PUT /api/lectures/{id}`，字段传 `null` = **不修改**，传 `''` = **清空**。这与标准 PUT 的「整体替换」不同，前端表单对可选字段传空串而非 null |
| 可删除状态 | 仅草稿；已发布及之后请走归档。删除为逻辑删除（`deleted=1`） |
| 删除越权 | 非本人且非管理员返回 40004 |
| 页面表现 | 编辑后列表行内容即时刷新；删除后行消失，若当前页已空则回退一页 |
| 截图 | `evidence/flow/1-7-edit-delete.png`（待补） |

---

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