# 前端设计｜lqk 负责章节（合并进 docs/frontend-design.md 时拷贝本节）

> 归属域：签到核销 / 评价 / 统计（流程终点）。组件 props/emits 与源码一一对应，
> 源码位置：`frontend/src/components/StatCard.vue`、`frontend/src/components/EmptyState.vue`。

## 1. 页面清单（lqk）

| 页面 | 路由文件 | 路径 | 角色可见 | 说明 |
|---|---|---|---|---|
| `views/checkin/Checkin.vue` | `router/modules/checkin.js` | `/checkin` | 1 / 2 / 3 | 签到核销（自助签到码 + 批量核销入口），批量核销按钮仅管理端可见；签到记录列表提供主讲/管理员「标记听讲」操作；写链路待报名端口 |
| `views/stats/Stats.vue` | `router/modules/stats.js` | `/stats` | 主办方 2 / 管理员 3 | 总览卡片 + 到场率柱状图（ECharts）+ 按讲座 ID 查询单场统计（报名/签到/到场率/评价数/均分） |
| `views/profile/Profile.vue` | `router/modules/stats.js` 同域挂载 | `/profile` | 1 / 2 / 3 | 个人中心（本人资料展示，复用 auth 域接口） |
| `views/NotFound.vue` | 根路由通配 | `/:pathMatch(.*)*` | 公开 | 404 占位 |

> 评价不建独立页面：评价面板为 `components/FeedbackPanel.vue`，挂在 zjx 的讲座详情页
> （`LectureDetail.vue`）；`router/modules/feedback.js` 当前为注释占位，不产生独立路由。

## 2. 复用组件

### 2.1 `StatCard.vue`（统计卡片）

纯展示组件，**无 `emit`、无具名插槽**；环比区域不传 `trend` 时整段不渲染。

| prop | 类型 | 默认值 | 校验 / 说明 |
|---|---|---|---|
| `title` | `String` | — | **必填**，指标名 |
| `value` | `Number \| String` | `0` | 指标值；`null` / `undefined` 显示 `-` |
| `suffix` | `String` | `''` | 单位后缀（`%` / `分` / `人` / `场` / `条`） |
| `type` | `String` | `'primary'` | 配色，枚举 `primary` / `success` / `warning` / `danger`，带 validator 白名单 |
| `trend` | `Number` | `null` | 环比数值，正升负降；不传则不展示环比标签 |
| `trendUnit` | `String` | `'%'` | 环比单位 |
| `trendLabel` | `String` | `'较上期'` | 环比说明文案 |

- 内部计算属性：`displayValue`（空值兜底 `-`）、`trendTagType`（`trend >= 0` 为 `success`，否则 `danger`）。
- 图标：环比升 `CaretTop`、降 `CaretBottom`，由 Element Plus 图标组件按符号切换。

### 2.2 `EmptyState.vue`（三态占位）

纯展示组件，**无 `emit`**；仅错误态提供默认插槽放「重试」按钮。

| prop | 类型 | 默认值 | 校验 / 说明 |
|---|---|---|---|
| `type` | `String` | `'empty'` | 状态，枚举 `empty` / `loading` / `error`，带 validator 白名单 |
| `description` | `String` | `''` | 自定义文案；不传走内置默认文案 |

- 默认文案：`loading` → `加载中…`；`error` → `加载失败，请稍后重试`；`empty` → `暂无数据`。
- 插槽：默认插槽，仅 `type === 'error'` 时渲染，用于放置重试按钮等额外操作。
- `loading` 态图标带 1.2s 旋转动画。

### 2.3 `FeedbackPanel.vue`（讲座评价面板）

挂在讲座详情页，自包含评价列表与提交表单；不向父组件抛评价数据变更事件。

| prop | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `lectureId` | `String \| Number` | — | 讲座 ID，拉取本讲座评价列表 |
| `registrationId` | `String \| Number` | `null` | 本人报名单 ID；未报名不传，仅展示列表 |
| `canFeedback` | `Boolean` | `false` | 是否展示提交表单（学生视角）；能否评价由后端校验 |

- 列表：`feedbackPage` 分页拉取，`el-rate` 只读展示评分；匿名评价（`anonymous=1`）展示「匿名用户」，非匿名且昵称为空展示「热心听众」。
- 提交：`feedbackCreate`，评分必选（1~5），评语可空、上限 500 字；提交中按钮 loading 防重复，成功后重置表单并刷新列表。
- 列表三态复用 `EmptyState`；写链路待报名状态推进端口接通，提交失败由请求拦截器统一弹错。
## 3. 状态管理

| store | 文件 | 职责 |
|---|---|---|
| `app` | `stores/app.js` | 侧边栏折叠等 UI 状态；字典类展示状态本地缓存。用户身份仍用 zjx 的 `user` store，不重复持有 token / 角色 |

## 4. 接口封装（`src/api/`）

| 文件 | 方法 | 路径 | 说明 |
|---|---|---|---|
| `checkin.js` | `checkinCreate(data)` | `POST /checkins` | 自助签到（写链路待端口） |
| `checkin.js` | `checkinBatch(data)` | `POST /checkins/batch` | 批量核销（写链路待端口） |
| `checkin.js` | `checkinPage(params)` | `GET /checkins` | 签到记录分页，参数 `lectureId? / userId? / page / pageSize` |
| `checkin.js` | `markAttended(registrationId)` | `PATCH /registrations/{id}/attended` | 标记已听讲（写链路待端口） |
| `feedback.js` | `feedbackCreate(data)` | `POST /feedbacks` | 提交评价（写链路待端口） |
| `feedback.js` | `feedbackPage(params)` | `GET /feedbacks` | 评价分页，参数 `lectureId? / page / pageSize` |
| `stats.js` | `getOverview(params)` | `GET /stats/overview` | 总览卡片六字段，参数 `startDate? / endDate?` |
| `stats.js` | `getLectureStats(lectureId)` | `GET /stats/lectures/{lectureId}` | 单场讲座统计 |
| `stats.js` | `getAttendanceRate(params)` | `GET /stats/attendance-rate` | 到场率列表，参数 `lectureId? / startDate? / endDate?` |

> 所有请求统一走 `api/request.js` 封装，页面不直接 `import axios`；响应拦截器解包 `Result.data`。

## 5. 交互约定（lqk 页面落地口径）

1. 列表 / 图表统一用 `EmptyState` 覆盖「加载中 / 空数据 / 错误」三态。
2. 提交按钮在请求中防重复点击；写链路接通后在页面层加 loading 锁。
3. 匿名评价由后端置空评价人，前端不做唯一匿名判断；`userName` 为空时展示占位文案。
4. 主键在 JSON 中为字符串（雪花 19 位），前端比较不用 `===` 与数字比较。
