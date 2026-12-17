# 前端设计说明书

> 项目：LectureSignPlatform（讲座签到与反馈平台）
> 对应代码：`frontend/`，基线提交 `feat/zjx-m2-closeout`
> 本文由 zjx 汇总，含 lhg（报名域）、lqk（签到/评价/统计域）各自章节，契约与源码逐项核对。

---

## 1 技术选型与基线

| 项 | 版本 | 选型理由 |
|---|---|---|
| Vue | 3.5.13 | 组合式 API 让「一个页面服务三种身份」的分支逻辑可以按能力拆成 computed，不必散在选项式钩子里 |
| Vite | 5.4.11 | 冷启动 0.5s 量级；`manualChunks` 能把 echarts / element-plus 拆成独立 chunk，避免首屏拉全量 |
| Element Plus | 2.8.8 | 表格、表单、日期选择器齐全，省掉自研成本；`el-table` 的具名插槽足够支撑 `PaginationTable` 的列定制 |
| Vue Router | 4.4.5 | 需要 `import.meta.glob` 做路由自动汇总（见 §3.1） |
| Pinia | 2.2.6 | 两个 store 足够；`pinia-plugin-persistedstate` 只给 UI 状态用 |
| axios | 1.7.9 | 拦截器机制成熟，统一剥 `Result` 外壳 |
| ECharts | 5.5.1 | 统计页柱状图；按需引入 `BarChart` + `GridComponent`，未引全量包 |
| dayjs | 1.11.13 | 时间格式化与区间计算，比手写 `Date` 运算可靠 |

构建约束（`vite.config.js`）：

- 别名 `@` → `src`，全项目统一，禁止出现 `../../` 相对路径穿越。
- 开发代理 `/api` → `http://127.0.0.1:8080`，**不做 rewrite**。后端 `context-path` 本身就是 `/api`，前端 `baseURL` 也是 `/api`，两边对齐后 `api/*.js` 里写路径一律不带 `/api` 前缀。
- `manualChunks` 用函数形式而非对象形式：对象形式在某个库暂时未被引用时会产出空 chunk 并告警。
- `chunkSizeWarningLimit: 1500`，单 chunk 上限放宽到 1.5MB，实际最大的是 `element`。

---

## 2 目录结构与分工边界

```
frontend/src/
├── api/                    接口封装，按业务域分文件
│   ├── request.js          ★ 唯一 axios 实例（zjx 独占）
│   ├── auth.js             zjx
│   ├── lecture.js          zjx
│   ├── registration.js     lhg
│   ├── checkin.js          lqk
│   ├── feedback.js         lqk
│   └── stats.js            lqk
├── components/             跨页面复用组件（7 个，见 §7）
├── layout/
│   └── MainLayout.vue      ★ 主布局 + 菜单生成（zjx 独占）
├── router/
│   ├── index.js            ★ 路由汇总 + 全局守卫（zjx 独占）
│   └── modules/            按域拆分，各人只改自己的文件
├── stores/
│   ├── user.js             ★ 登录态（zjx 独占）
│   └── app.js              UI 状态
├── utils/
│   └── auth.js             ★ token 读写（zjx 独占）
└── views/                  页面，按域分目录
    ├── Login.vue、Home.vue、NotFound.vue
    ├── lecture/            zjx（含 rules.js 流转规则）
    ├── registration/       lhg
    ├── checkin/            lqk
    ├── stats/              lqk
    └── profile/            lqk
```

**分工边界的落地方式**：标 ★ 的四个文件由 zjx 独占维护，其余人不得修改。三人同时改同一个文件必然冲突，所以把「共享」压到最小：新增页面只动自己域内的 `router/modules/<域>.js`，菜单自动出现；新增接口只动自己域内的 `api/<域>.js`。

实际规模：`.vue` 21 个、`.js` 19 个（含 6 个路由模块、7 个 api 文件）。

---

## 3 路由与菜单

### 3.1 自动汇总机制

`router/index.js` 不写业务路由，而是用 `import.meta.glob('./modules/*.js', { eager: true })` 收集所有模块文件的默认导出数组，平铺后作为 `MainLayout` 的 `children`：

```js
const businessRoutes = Object.values(
  import.meta.glob('./modules/*.js', { eager: true })
).flatMap((mod) => mod.default || [])
```

好处是加页面零冲突：lhg 加报名页、lqk 加统计页，各自只改自己的文件，`index.js` 一行不动。

### 3.2 meta 约定

| 字段 | 作用 | 缺失时行为 |
|---|---|---|
| `title` | 菜单名，同时用于 `document.title` | 不进菜单，但路由可访问 |
| `group` | 菜单分组名 | 归入兜底分组「其他」 |
| `roles` | 可见角色码数组，`1` 学生 / `2` 主办方 / `3` 管理员 | 所有角色可见 |
| `hidden` | `true` 表示不进菜单（详情页用） | 正常进菜单 |
| `public` | `true` 表示免登录（登录页、404） | 需登录 |
| `icon` | 侧边栏图标名，取自 `@element-plus/icons-vue` | 兜底 `Document` |

菜单由 `MainLayout.vue` 直接遍历路由表生成：按 `meta.group` 聚合、按 `meta.roles` 过滤当前角色，**不存在第二份菜单配置**，因此不会出现「路由加了但菜单没加」的漏配。

### 3.3 实际路由表

| 路径 | name | title / group | roles | 归属 |
|---|---|---|---|---|
| `/login` | Login | 登录 / public | — | zjx |
| `/home` | Home | 工作台 / 概览 | 1,2,3 | zjx |
| `/lectures` | LectureList | 讲座列表 / 讲座 | 1,2,3 | zjx |
| `/lectures/:id` | LectureDetail | 讲座详情（hidden） | 1,2,3 | zjx |
| `/registrations` | MyRegistration | 我的报名 / 报名 | 1,2,3 | lhg |
| `/registrations/:id` | RegistrationDetail | 报名详情（hidden） | 1,2,3 | lhg |
| `/waitlist` | WaitlistManage | 候补与名额 / 报名 | 2,3 | lhg |
| `/checkin` | Checkin | 签到核销 / 签到 | 1,2,3 | lqk |
| `/stats` | Stats | 数据统计 / 统计 | 2,3 | lqk |
| `/profile` | Profile | 个人中心 / 账号（hidden） | 1,2,3 | lqk |
| `/:pathMatch(.*)*` | NotFound | 页面不存在 / public | — | zjx |

**路径采用复数形式 `/lectures`、`/registrations`**，与后端接口风格一致。这不是美观问题：lqk 的「我的报名」页里已有 `router.push('/lectures/' + lectureId)` 的跳转，若前端路由改成 `/lecture/detail/:id`，两处必然对不上，留下死链。

**讲座表单不是独立路由**。`LectureForm.vue` 是弹窗组件，被 `LectureList`（新建/编辑）和 `LectureDetail`（编辑）以 `v-model` 方式调用，因此路由表里没有 `/lecture/create` 这一项。这一设计避免了「表单页和列表页各持一份表单状态」的同步问题。

### 3.4 全局守卫

`router.beforeEach` 三段判断，顺序不能换：

1. **未登录拦截**：`!token && !isPublic` → `/login?redirect=<原路径>`。`redirect` 由登录页消费，登录后跳回原页面而不是一律回首页。
2. **已登录访问登录页**：`token && to.path === '/login'` → `/home`，避免重复登录。
3. **角色校验**：`meta.roles` 不含当前 `roleCode` → `/home`。这是**体验层**拦截，不是安全边界；真正的权限由后端 `UserContext` + 各 Service 校验，前端绕过路由守卫拿到的也只是一堆 40004。

`document.title` 在守卫里统一设置，格式 `<页面名> · 讲座签到与反馈平台`。

---

## 4 登录态管理

### 4.1 为什么不把 token 放 pinia persist

`request.js` 的请求拦截器要在每个请求发出前读 token，而拦截器可能早于 pinia 实例化执行。若拦截器 `import { useUserStore }`，会形成

```
request.js → stores/user.js → api/auth.js → request.js
```

的循环依赖，运行时报 `getActivePinia was called with no active Pinia`。

解法是把 token 的存取下沉到 `utils/auth.js`，只操作 `localStorage`，不依赖任何框架：

| key | 内容 |
|---|---|
| `lsp_token` | JWT 字符串 |
| `lsp_user_info` | `{ id, username, realName, roleCode, roleName }` JSON |

`stores/user.js` 在 `state()` 初始化时主动读一次，保证刷新页面后仍是登录态；`request.js` 直接调 `getToken()`，两边都只是读一个字符串，没有依赖关系。

### 4.2 user store 的能力

| 成员 | 类型 | 说明 |
|---|---|---|
| `token` / `userInfo` | state | 初始化时从 localStorage 读 |
| `isLogin` | getter | `Boolean(token)` |
| `roleCode` / `roleName` / `nickname` / `userId` | getter | `nickname` 依次取 `realName` → `username` → `'未登录'` |
| `login(payload)` | action | 调 `/auth/login`，校验 `data.token` 存在后写 state + localStorage；缺 token 直接抛错，避免带着空 token 继续跑 |
| `fetchCurrentUser()` | action | 调 `/auth/me`，用于刷新后同步角色与昵称 |
| `resetAuth()` | action | 只清本地，不发请求（拦截器 401 时用） |
| `logout()` | action | 先调 `/auth/logout`，`finally` 里清本地——后端挂了也必须能退出 |

### 4.3 app store

只存 `sidebarCollapsed`，用 `pinia-plugin-persistedstate` 持久化到 `lsp_app`，`pick` 只挑这一个字段。UI 状态与业务状态严格分开，避免「清登录态时把侧边栏折叠状态一起清了」。

---

## 5 请求层设计

`api/request.js` 是全项目唯一的 axios 实例，页面禁止直接 `import axios`。

### 5.1 响应解包

后端所有接口返回 `Result{code, msg, data}`，拦截器在 `code === 0` 时**直接返回 `data`**，因此业务代码写 `const list = await getLectureList()` 拿到的就是 `PageVO` 本身，不需要 `res.data.data`。

非 `Result` 结构（`typeof body.code === 'undefined'`，如文件流）原样返回，不做解包。

### 5.2 错误分支

| 条件 | 处理 |
|---|---|
| `code === 0` | 返回 `data` |
| `code ∈ {40003, 10003, 401}` | 清登录态 → 提示「登录已失效」→ 跳登录页（带 `redirect`） |
| 其他业务码 | `ElMessage.error(msg)` + reject |
| HTTP 401 / 403 | 同上，跳登录 |
| `ECONNABORTED` | 提示「请求超时」 |
| HTTP 404 | 提示「接口不存在，后端可能还没实现」 |
| HTTP ≥ 500 | 提示「服务器异常，请查看后端控制台日志」 |
| 无响应 | 提示「网络异常，请确认后端服务已启动」 |

`40003`（未登录）与 `10003`（凭证无效）对前端处理方式相同，但后端刻意把语义分开，前端两个都要收。改动 `UNAUTHORIZED_CODES` 必须同步后端 `JwtInterceptor`。

### 5.3 两个细节

1. **并发 401 只跳一次**：模块级 `redirecting` 锁。页面同时发三个请求、token 又恰好过期时，不加锁会弹三次提示、跳转三次。
2. **动态 import router**：`redirectToLogin` 里用 `await import('@/router')` 而非顶部静态 import，否则 `request.js` 与 `router` 形成循环依赖。

### 5.4 业务代码的 catch 边界

失败提示统一在拦截器里做，页面不重复写 `try/catch + ElMessage.error`。只有需要额外分支时才 `catch`——典型场景是报名返回「名额已满自动转候补」，需要根据 `status` 展示不同文案。

---

## 6 页面清单

19 个视图文件 = 18 个路由页面 + 1 个弹窗组件（`LectureForm.vue`），复用组件 8 个。
前端结构也做了 lint 约束：`eslint.config.js`（ESLint 9 flat config，`js.configs.recommended` + `pluginVue flat/essential`）、`.prettierrc.json`（单引号 / 无分号 / 100 列）、根目录 `.editorconfig`，
`npm run lint` 当前 **0 error 0 warning**，`npm run build` 正常产出。

### 6.1 公共页（zjx）

| 页面 | 关键实现 |
|---|---|
| `Login.vue` | 表单校验（用户名必填、密码 ≥ 6 位）；回车提交；登录成功后按 `route.query.redirect` 跳转，无 redirect 则 `/home`；演示账号写在页面上（`admin` / `teacher01` / `stu2024001`，密码 `LSP@2026`） |
| `Home.vue` | 工作台。按 `roleCode` 显示「我的模块」（包名/前端目录/负责表）；右上「检查后端连接」调 `GET /health`，返回 `database === 'UP'` 判定连通 |
| `NotFound.vue` | 404 占位，`public: true` |

### 6.2 讲座域（zjx）

**`LectureList.vue`** —— 三段筛选 + 分页表格 + 行级动作分流。

- 筛选条件拆成三个独立 ref：`conditions`（keyword / status / 起止日期）、`page`、`pageSize`。分开持有是为了「查询时页码重置为 1」而「翻页时不重置筛选条件」。
- `total` 必须 `Number(data.total)`：后端把 `Long` 全序列化成字符串，直接参与分页计算会得到 `"12"` 字符串拼接的错误结果。
- 行级动作由 `canOperate(row)` 判定：管理员全放行，主办方仅 `organizerId === userId`。按钮隐藏只是体验，后端 `getOwned()` 仍会校验并返回 40004。
- 删除后若当前页已空，回退一页，避免停在空白页。

**`LectureForm.vue`** —— 新建/编辑共用弹窗。

- `el-date-picker` 必须设 `value-format="YYYY-MM-DD HH:mm:ss"`。后端 `JacksonConfig` 把 `LocalDateTime` 的反序列化格式固定为这个，默认的 Date 对象会被序列化成 `2026-12-20T10:00:00.000Z`，后端报 40001。
- 可选字段传 `''` 而非 `null`：PUT 语义是「`null` = 不修改，空串 = 清空」，想把简介清空必须传 `''`。
- 支持「保存并立即发布」：先 `createLecture` 拿 id，再 `changeLectureStatus(id, 1)`。发布可能因「开始时间已过」被拒（40001），此时草稿已建成，提示文案要说明这一点，不能让用户以为整体失败。

**`LectureDetail.vue`** —— 一个页面服务三种身份。

| 身份 | 可见内容 |
|---|---|
| 学生 | 讲座信息 + 报名/取消报名按钮 + 评价面板（可提交） |
| 主办方（本人）/ 管理员 | 讲座信息 + 签到码 + 编辑/状态流转/删除 + 进入报名管理 + 评价列表 |
| 主办方（非本人） | 只读讲座信息 + 评价列表 |

- 签到码由后端按角色裁剪：学生拿到的 `signCode` 是 `null`，前端只判空，不做二次隐藏。
- 状态流转按钮由 `transitionsOf(lecture.status)` 生成，配合 `transitionTip` 给出确认文案。

**`rules.js`** —— 讲座状态流转规则的唯一来源。

```js
TRANSITIONS = {
  0: [1],        // 草稿 → 已发布
  1: [2, 3],     // 已发布 → 已截止 | 进行中
  2: [3],        // 已截止 → 进行中
  3: [4],        // 进行中 → 已结束
  4: [5],        // 已结束 → 已归档
  5: []          // 已归档，终态
}
```

`transitionsOf(status)` 显式拦截 `null` / `undefined` / `''`，并要求 `Number.isInteger`。**这里踩过坑**：`Number(null) === 0`，若不拦截，草稿会命中 `TRANSITIONS[0]` 渲染出「发布」按钮，把「数据还没加载完」误判成「草稿可发布」。抽公共函数时还踩过第二个坑——模板里写 `transitionsOf(row)` 而不是 `transitionsOf(row.status)`，导致按钮全部消失。教训是抽函数后必须 grep 所有调用点。

### 6.3 报名域（lhg）

| 页面 | 关键实现 |
|---|---|
| `MyRegistration.vue` | 我的报名分页列表；状态标签用 `StatusTag kind="registration"`；点击行跳 `/registrations/:id`；讲座标题可跳 `/lectures/:id` |
| `RegistrationDetail.vue` | 报名单详情 + 状态时间线（来自 `status_log`）+ 可执行动作（取消报名）；时间线按 `create_time` 正序，展示 `from_status → to_status` 与 `operator_type` |
| `WaitlistManage.vue` | 候补队列按 `queue_no` 正序；支持审核、候补转正、未签到取消；接收 `?lectureId=` 参数从讲座详情页跳入 |

### 6.4 签到 / 评价 / 统计域（lqk）

**`Checkin.vue`** —— 三张卡片，按角色渲染。

| 卡片 | 可见角色 | 说明 |
|---|---|---|
| 自助签到 | 学生（`roleCode === 1`） | 填讲座 ID + 签到码，`POST /checkins` |
| 批量核销 | 主办方 / 管理员 | 填讲座 ID + 逗号分隔的报名单 ID，`POST /checkins/batch` |
| 签到记录 | 主办方 / 管理员 | 分页列表 + 「标记听讲」操作 |

签到记录卡片对主办方/管理员可见、对学生隐藏。这不只是 UI 收敛：`GET /checkins` 返回他人 `registrationId` 与 `operatorId`，学生本不该读，后端 `CheckinRecordService#page` 已加角色校验（学生 40004），前端隐藏卡片是同步避免无效请求。

**`Stats.vue`** —— 总览 6 张 `StatCard` + ECharts 到场率柱状图 + 单场查询。

- 总览字段：讲座总数、有效报名、签到人数、评价总数、平均到场率、平均评分。
- 柱状图按讲座展示到场率，`attendanceRate` 由后端算好，前端不做二次除法——分子分母口径只允许有一处定义。
- 支持 `startDate` / `endDate` 筛选；起止倒置后端返回 32001。

**`Profile.vue`** —— 个人中心。上半展示 `userStore` 里的昵称/用户名/角色/用户 ID；下半是修改密码表单（旧密码 + 新密码 + 确认），走 `PUT /auth/password`。新密码确认由前端 `validator` 校验一致，实际强度与正确性由后端判断。

---

## 7 复用组件（7 个）

### 7.1 `SearchBar.vue`（zjx）

配置驱动的查询栏，组件本身不认识任何业务字段。

| prop | 类型 | 说明 |
|---|---|---|
| `fields` | `Array` | 字段配置：`{ key, label, type, placeholder, options, width }`，`type` 支持 `input` / `select` / `daterange` / `datetimerange` |
| `modelValue` | `Object` | 查询条件对象 |
| `loading` | `Boolean` | 查询按钮 loading |

| emit | 载荷 | 时机 |
|---|---|---|
| `update:modelValue` | 条件对象 | 任一字段变化 |
| `search` | 条件对象 | 点「查询」或输入框回车 |
| `reset` | — | 点「重置」 |

`extra` 具名插槽放右侧动作（如「新建讲座」），视觉上与查询按钮同行。

### 7.2 `StatusTag.vue`（zjx）

两套字典用 `kind` 切换，解决「后端加一个状态要改三处」的问题。

| prop | 类型 | 默认 | 说明 |
|---|---|---|---|
| `status` | `Number \| String` | `null` | `kind=lecture` 传数字 code，`kind=registration` 传枚举名 |
| `kind` | `String` | `'lecture'` | `lecture` / `registration` |
| `size` | `String` | `'small'` | el-tag 尺寸 |
| `effect` | `String` | `'light'` | el-tag 风格 |

两套字典风格不同不是笔误：`LectureStatus` 用数字码（与 `meta.roles` 的 `[1,2,3]` 比较方式一致），`RegistrationStatus` 用枚举名（数据库存的就是枚举名，`status_log` 直接 select 出来就是「候补 → 已报名」，答辩现场不用翻译）。

容错：`null` / 空串 / 查不到时渲染灰色「—」或「未知状态」，**绝不返回 `undefined`**——模板里读 `undefined.label` 会让整个列表白屏。

### 7.3 `PaginationTable.vue`（lhg）

| prop | 说明 |
|---|---|
| `data` / `columns` / `total` / `page` / `pageSize` | 表格数据与分页状态 |
| `loading` / `error` / `errorText` | 三态控制 |
| `rowKey` / `pageSizes` | 行主键、每页条数选项 |

| emit | 时机 |
|---|---|
| `page-change` / `size-change` | 翻页、改每页条数 |
| `retry` | 错误态点「重新加载」 |

列内容通过 `columns[].slot` 指定的具名插槽渲染，组件不认识任何业务字段。`error` 为真时整表替换成 `el-result` + 重试按钮，避免「请求失败」显示成「暂无数据」。

### 7.4 `FormDialog.vue`（lhg）

新增/编辑复用弹窗，表单内容由使用方通过默认插槽塞入。

| prop | 默认 | 说明 |
|---|---|---|
| `modelValue` | `false` | 显隐 |
| `mode` | `'create'` | `create` / `edit`，决定标题前缀与按钮文案 |
| `title` | `''` | 业务名词，如「审核报名」 |
| `width` | `'520px'` | 宽度 |
| `submitting` | `false` | 提交中：按钮 loading + 禁止关闭 |

| emit | 说明 |
|---|---|
| `update:modelValue` | 显隐同步 |
| `submit` | 点确定 |
| `closed` | 关闭动画结束，父组件在此重置表单 |

`submitting` 时禁止关闭（`close-on-press-escape` 关闭、取消按钮 disabled），否则用户以为没提交成功会再点一次。关闭时组件不自己清空表单，由父组件在 `@closed` 里 `reset`。

### 7.5 `StatCard.vue`（lqk）

纯展示，无 emit、无具名插槽。

| prop | 类型 | 默认 | 说明 |
|---|---|---|---|
| `title` | `String` | — | 必填，指标名 |
| `value` | `Number \| String` | `0` | `null` / `undefined` 显示 `-` |
| `suffix` | `String` | `''` | 单位（`%` / `分` / `人` / `场` / `条`） |
| `type` | `String` | `'primary'` | `primary` / `success` / `warning` / `danger`，带 validator 白名单 |
| `trend` | `Number` | `null` | 环比，正升负降；不传则整段不渲染 |
| `trendUnit` / `trendLabel` | `String` | `'%'` / `'较上期'` | 环比单位与说明 |

`trendTagType` 计算属性：`trend >= 0` 为 `success`，否则 `danger`。图标按符号切 `CaretTop` / `CaretBottom`。

### 7.6 `EmptyState.vue`（lqk）

三态占位，无 emit。

| prop | 类型 | 默认 | 说明 |
|---|---|---|---|
| `type` | `String` | `'empty'` | `empty` / `loading` / `error`，带 validator |
| `description` | `String` | `''` | 不传走内置文案 |

内置文案：`loading` → 加载中…；`error` → 加载失败，请稍后重试；`empty` → 暂无数据。默认插槽仅 `type === 'error'` 时渲染，用于放重试按钮。`loading` 态图标带 1.2s 旋转动画。

### 7.7 `FeedbackPanel.vue`（lqk）

挂在讲座详情页，自包含评价列表与提交表单。

| prop | 类型 | 默认 | 说明 |
|---|---|---|---|
| `lectureId` | `String \| Number` | — | 拉取本讲座评价列表 |
| `registrationId` | `String \| Number` | `null` | 本人报名单 ID；未报名不传，仅展示列表 |
| `canFeedback` | `Boolean` | `false` | 是否展示提交表单；能否评价仍由后端校验 |

- 列表：`feedbackPage` 分页，`el-rate` 只读展示；匿名评价展示「匿名用户」，非匿名但昵称为空展示「热心听众」。
- 提交：评分必选 1~5，评语可空、上限 500 字；提交中 loading 防重复，成功后重置表单并刷新列表。
- 列表三态复用 `EmptyState`；失败提示由拦截器统一弹出。

`LectureDetail.vue` 的调用方式：

```html
<FeedbackPanel
  :lecture-id="lecture.id"
  :registration-id="myRegistration?.id"
  :can-feedback="isStudent"
/>
```

---

## 8 交互与体验约定

1. **三态必做**：列表/图表必须能区分「加载中 / 空数据 / 请求失败」，不允许都显示成空白表格。
2. **提交防重**：提交按钮 `loading` + `disabled` 双保险；`FormDialog` 在提交中禁止关闭。
3. **主键是字符串**：后端把所有 `Long` 序列化成字符串（雪花 19 位超出 JS 安全整数范围），比较主键不要用 `===` 与数字比，`total` 做算术前先 `Number()`。
4. **错误提示不重复**：拦截器已 `ElMessage.error`，页面不再重复弹；只在需要差异化文案时才 `catch`。
5. **权限双保险**：前端 `meta.roles` + 按钮隐藏是体验层，后端每个写接口都有独立校验，不依赖前端。
6. **不做前端假过滤**：草稿对非本人不可见由后端返回 11001，前端不做「拿到再隐藏」，那只是把数据藏起来。

---

## 9 构建与部署衔接

- 开发：`npm run dev`（5173），`/api` 代理到 8080。
- 构建：`npm run build` 输出 `dist/`，`manualChunks` 拆成 `vue` / `element` / `echarts` 三个 vendor chunk。
- 容器：多阶段构建，`node:22` 编译 → `nginx:alpine` 托管；`nginx.conf` 里 `try_files $uri $uri/ /index.html` 支撑 history 路由，`/api` 反代到后端 Service。SPA 回退已验证：`/checkin`、`/stats`、`/lectures/:id`、`/profile` 直接访问均返回 200。

---

## 10 已知限制与后续可做

| 项 | 现状 | 影响 |
|---|---|---|
| `CheckinRecordVO.userName`、`RegistrationVO.userName` 恒为 `null` | 跨模块用户只读端口未就绪 | 列表「学生」列显示为空，VO 与 Service 注释均已注明 |
| 批量核销的「部分成功」语义 | `transit` 标 `Propagation.MANDATORY`，写库阶段异常会把外层事务标 rollback-only | 当前靠写前充分前置校验规避；并发下仍可能整批回滚。彻底修法是把每条核销拆到 `REQUIRES_NEW` |
| 用户管理无前端页面 | 仅后端接口 + Knife4j/Apifox 演示 | 属需求范围约定，非缺陷 |
| 讲座表单无独立路由 | `LectureForm` 为弹窗组件 | 无法通过 URL 直达新建页；换来的是表单状态不与列表页重复持有 |

---

*文档版本：2026-12-09 · 对应代码基线 `feat/zjx-m2-closeout`*
