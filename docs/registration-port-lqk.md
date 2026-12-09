# 报名域对接端口需求｜lqk 侧（签到核销 / 评价 / 统计）

> 用途：`docs/requirements.md` 9.4 跨域端口表的补充素材，由 zjx 汇总；实现方为 registration 域（lhg）。
> 铁律：lqk 不注入报名域 Mapper、不直连 `RegistrationStateMachine`、不直接 `update registration set status`；
> 报名单的读取与状态变更一律走下方端口，端口只返回最小视图（VO/摘要），不返回对方 Entity。

## 1. 现状与缺口

- 状态机 `RegistrationStateMachine.ALLOWED` 已登记 lqk 需要的三段流转：
  `REGISTERED → CHECKED_IN`、`CHECKED_IN → ATTENDED`、`ATTENDED → EVALUATED`。
- 缺口在报名域上层：`RegistrationService` 目前只暴露面向 HTTP 的报名 / 取消 / 审核 / 转正 / 未签到方法，
  **未对外提供**供其他域内部调用的状态推进入口，也没有跨域只读查询端口（`findByLectureAndUser` 为 private）。
- 签到码比对（`30001`）需讲座域在只读摘要中暴露本场 `signCode`：当前 `LectureBrief` 仅带容量 / 状态 / 起止时间，
  未带签到码；自助签到时录入码与本场讲座码的一致性校验待该端口扩展后接通，空码由入参 `@NotBlank` 兜底。
- lqk 侧已落地：签到 / 评价 / 只读列表与统计聚合；四个写链路接口（自助签到、批量核销、标记听讲、提交评价）
  的端口声明（`com.lecturesignplatform.checkin.port` 下 `RegistrationReadPort` / `RegistrationTransitionPort` / `RegistrationBrief`）、
  Service 编排骨架与 Controller 写映射已落地并编译通过；待报名域提供适配 Bean 后接通。

## 2. 只读查询端口需求（建议名 `RegistrationReadPort`）

参照 `LectureQueryPort` 的依赖倒置模式：接口在使用方（lqk）`checkin/port` 包声明、报名域在该接口上写适配 Bean 实现，`ObjectProvider` 可空兜底。

| 方法 | 入参 | 返回 | 用途 |
|---|---|---|---|
| `findById(registrationId)` | 报名单 ID | 报名单摘要 `RegistrationBrief`（`id / lectureId / userId / status / queueNo`），不存在返回 `null` | 签到 / 听讲 / 评价前定位报名单，校验归属与状态 |
| `findByLectureAndUser(lectureId, userId)` | 讲座 ID、用户 ID | 同上摘要，不存在返回 `null` | 学生自助签到时按「讲座 + 当前登录人」定位报名单 |
| `mapByIds(registrationIds)` | 报名单 ID 集合 | `Map<Long, RegistrationBrief>`，空集合返回空 Map | 列表批量回填报名单归属，配合 `UserLookupPort` 回填昵称，避免 N+1 |

> 摘要 `status` 用枚举名字符串（与 `status_log` 持久化口径一致）；不返回报名单 Entity，不暴露队列内部字段以外的实现细节。

## 3. 状态推进入口需求（建议名 `RegistrationTransitionPort`）

每个方法内部必须走 `RegistrationStateMachine.transit(...)`：校验流转合法性、带旧状态做条件更新、写 `status_log`。
非法流转由报名域抛 `20001 非法状态流转`；报名单不存在抛 `20002`。

| 方法 | 前置状态 | 目标状态 | 触发场景 |
|---|---|---|---|
| `checkIn(registrationId, operatorId, operatorType, remark)` | `REGISTERED` | `CHECKED_IN` | 学生自助签到 / 主讲人批量核销成功后推进 |
| `markAttended(registrationId, operatorId, operatorType, remark)` | `CHECKED_IN` | `ATTENDED` | 主讲人对已签到记录标记「已听讲」 |
| `markEvaluated(registrationId, operatorId, operatorType, remark)` | `ATTENDED` | `EVALUATED` | 评价写入成功后推进为「已评价」 |

- `operatorType` 沿用报名域口径：`USER` / `ADMIN` / `SYSTEM`；自助签到 `operatorId` 为当前登录学生，批量核销 / 听讲标记为操作人。
- 方法应可被其他域在事务内调用；`transit` 的事务传播为 `MANDATORY`，由外层业务事务包裹。

## 4. lqk 侧调用时序与事务边界

1. **自助签到**：`findByLectureAndUser` 定位报名单 → 校验签到码 / 时间窗 / 重复签到（lqk 错误码 30001~30004）→
   写 `checkin_record` → 调 `checkIn` 推进；任一环节失败整体回滚，不留签到记录。
2. **批量核销**：逐条 `findById` 校验，合法条目写 `checkin_record` 并 `checkIn`；非法条目计入失败明细，不影响其余成功条目。
3. **标记听讲**：`findById` 校验已签到 → 调 `markAttended`，写 `status_log` 由报名域负责。
4. **提交评价**：`findById` 校验 `ATTENDED`、未重复评价 → 写 `feedback` → 调 `markEvaluated`；失败回滚评价记录。

## 5. 昵称回填依赖

签到 / 评价表只存 `registration_id`，昵称回填链路为：
`registration_id` →（`RegistrationReadPort.mapByIds`）→ `userId` →（`UserLookupPort.findRealNames`）→ 昵称。
`UserLookupPort` 已由 auth 域 `UserLookupAdapter` 实现；缺的是前半段报名只读端口。匿名评价（`anonymous=1`）一律不返回评价人。

## 6. 错误码归属

| 段位 | owner | 用途 |
|---|---|---|
| 30001~30004 | lqk | 签到码无效 / 重复签到 / 不在签到时间窗 / 未报名 |
| 31001~31003 | lqk | 重复评价 / 未听讲不能评价 / 评分越界 |
| 20001 / 20002 | lhg | 非法状态流转 / 报名单不存在（报名域兜底抛出） |
| 40003 / 40004 | 公共 | 未登录 / 无权限，不在 lqk 段位新增 |
