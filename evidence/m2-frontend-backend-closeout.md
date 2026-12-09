# 前后端收尾与回归记录（2026-12-09）

> 本轮在 M2 已判定通过的基础上，把前后端剩余的可做项补齐并做完整回归。
> 采集环境：Windows 11 + JDK 17 + Node 22.22.2，MySQL 8.0.40 容器（宿主 3307），
> 后端本地 `spring-boot:run`（8080），前端 Vite dev（5173），浏览器为真实 Chrome。

## 一、本轮修改的四个点

| # | 位置 | 问题 | 处理 |
|---|---|---|---|
| 1 | `checkin/service/CheckinRecordService#checkin` | **签到码从未校验**。`CHECKIN_CODE_INVALID(30001)` 定义了但全项目无一处抛出，任何已报名的人随便填一串字符都能核销，签到码作为"现场凭证"完全失效 | `LectureBrief` 增加 `signCode` 字段（两个构造点同步），`LectureQueryAdapter` 从 `lecture.sign_code` 映射，签到前与库值比对，不符抛 30001。**不校验格式**：生成器产出 `LS`+6 位，而 seed 是 `QC200101`，按格式拒绝会挡掉合法数据 |
| 2 | `checkin/service/CheckinRecordService#page` | `query.getUserId()` 收下但不下推 SQL，前端 API 契约已声明 `userId?` 却无效 | `RegistrationReadPort` 新增 `default List<Long> findIdsByUser`（默认空集合，不破坏实现类），适配器用 `selectList` 覆盖；`page` 在 `userId` 非空时按 `registrationIds` 过滤，映射为空直接返回空页（**不退化成不过滤**） |
| 3 | `views/stats/Stats.vue` | **统计页柱状图永远空白**。`renderChart()` 在 `rateLoading=false` 之前调用，此时模板 `v-if="rateLoading"` 仍占位，`.chart` 未挂载，`chartRef` 为 null 静默 return | loading 置 false 后再 `await nextTick()` 初始化；实测 `canvas` 数量由 0 变 1 |
| 4 | `frontend/index.html` | 浏览器默认请求 `/favicon.ico` 返回 404，控制台报错 | 内联 SVG data URI 图标（项目无 `public/` 目录，引用外部路径会被 SPA 回退成 HTML） |

附带优化：柱状图 X 轴讲座标题超过 8 字截断加省略号，完整标题由 tooltip 显示。

## 二、后端接口回归（真实调用，非推断）

### 2.1 全链路五步

新建讲座（`2130592565087531010`）→ 发布生成签到码 `LS8K5B85` → 学生报名 → 模拟时间流逝 → 签到 → 标记听讲 → 评价。

| 步骤 | 接口 | 结果 |
|---|---|---|
| 创建 | `POST /lectures` | `code=0`，状态 DRAFT，`signCode=null` |
| 发布 | `PATCH /lectures/{id}/status` | `code=0`，状态 PUBLISHED，`signCode=LS8K5B85` |
| 报名 | `POST /lectures/{id}/registrations` | `code=0`，`registrationId=2130592598197366785`，REGISTERED |
| 签到 | `POST /checkins` | `code=0` |
| 听讲 | `PATCH /registrations/{id}/attended` | `code=0` |
| 评价 | `POST /feedbacks` | `code=0` |

`registration.status` 终态 `EVALUATED`，`status_log` 四条完整：
`NULL→REGISTERED→CHECKED_IN→ATTENDED→EVALUATED`。

### 2.2 签到码两条分支

| 场景 | 入参 | 返回 |
|---|---|---|
| 错误码 | `WRONG123` | `30001 签到码无效` |
| 正确码（小写 + 前后空格） | `  ls8k5b85  ` | `code=0`（trim + 忽略大小写） |

### 2.3 权限与异常分支

| 场景 | 期望 | 实测 |
|---|---|---|
| 学生查签到列表 | 40004 | `40004 没有操作权限` |
| 未登录查签到列表 | 40003 | `40003 未登录或登录已失效` |
| 学生批量核销 | 40004 | `40004 没有操作权限` |
| 重复签到 | 30002 | `30002 该讲座你已经签到过了` |
| 重复评价 | 31001 | `31001 你已经评价过该讲座` |
| 已评价再标听讲 | 20001 + 明确提示 | `20001 该报名单已标记过听讲，无需重复操作` |
| 批量核销（2 条合法 + 1 条不存在） | 2 成功 / 1 失败 | `successCount=0`（选中的两条本已有签到，均正确报"已签到"）；改用 2002 的 3003/3004 重测 → `successCount=2`，`checkin_method=3`，状态推进到 CHECKED_IN |

### 2.4 userId 过滤

| 查询 | 结果 |
|---|---|
| 全站签到列表 | `total=8` |
| `userId=1003`（stu2024001） | `total=1`，仅返回其本人的报名单 |
| `userId=999999`（不存在） | `total=0`（未退化成全站） |

### 2.5 统计口径

干净 seed 下 `GET /stats/overview`：讲座 10 / 有效报名 10 / 签到 7 / 到场率 **70.00%** / 均分 4.5。
逐场到场率最高 100%，**无一条超过 100%**。

## 三、前端三角色实机验证

21 项断言全部通过（真实 Chrome + Vite dev + 真实后端）。

| 断言 | 结果 |
|---|---|
| 三角色登录后均跳转 `/home` | 通过 |
| 学生菜单含「讲座」「我的报名」，不含「统计」「候补」 | 通过 |
| 教师/管理员菜单含「候补与名额」「统计」 | 通过 |
| 学生签到页只有「自助签到」卡片（无「签到记录」） | 通过 |
| 教师签到页含「批量核销」+「签到记录」 | 通过 |
| 学生签到被时间窗拒绝（seed 讲座已结束，返回 30003） | 通过 |
| 管理员可打开 6 个页面且主内容非空 | 通过 |
| 讲座列表渲染 10 行真实数据 | 通过 |
| 统计页 ECharts 画布存在（`canvas=1`） | 通过 |
| 无未捕获 JS 异常、无 404 资源 | 通过 |

## 四、截图

| 文件 | 内容 |
|---|---|
| `m2-roles-01-student-home.png` | 学生工作台 |
| `m2-roles-02-student-checkin.png` | 学生签到页（仅自助签到卡片 + 时间窗拒绝提示） |
| `m2-roles-03-teacher-checkin.png` | 教师签到页（批量核销 + 签到记录） |
| `m2-roles-04-admin-stats.png` | 统计页（6 张卡片 + 到场率柱状图） |
| `m2-roles-05-admin-lectures.png` | 讲座列表（10 行） |

## 五、构建与代码状态

- 后端 `mvnw -o compile`：EXIT=0
- 前端 `npm run build`：EXIT=0，9.13s
- 临时验证脚本（`e2e-roles.cjs`、`probe.cjs`）已删除，未入库
- 数据库已恢复干净 seed：10 讲座 / 14 报名 / 7 签到 / 2 评价

## 六、仍存在的已知限制

1. **`CheckinRecordVO.userName` 恒为 null**：签到表只存 `registration_id`，昵称需经用户只读端口回填，该端口尚未建立。属跨域改造，非本轮范围。
2. **批量核销的部分成功语义**：`transit` 标了 `Propagation.MANDATORY`，异常穿过事务代理会把外层标记 rollback-only，循环内 `catch` 无法阻止整体回滚。当前靠写前充分校验规避，并发下仍可能整批回滚（记为 R-07）。
3. **`/profile` 不在侧边栏**：`meta.hidden: true` 是刻意设计，入口在右上角用户下拉，非缺陷。
