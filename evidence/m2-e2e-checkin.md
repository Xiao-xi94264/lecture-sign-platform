# M2 主流程闭环验证（签到 / 听讲 / 评价）

> 采集时间：2026-12-09 15:56 ~ 16:02（UTC+8）
> 环境：本地 `spring-boot:run`（JDK 17.0.20，端口 8080，context-path `/api`）+ 容器 MySQL `127.0.0.1:3307` + Vite dev（5173）
> 基线：分支 `feat/zjx-m2-closeout`，起点 `79789be`
> 目的：验证补上 `RegistrationReadPort` / `RegistrationTransitionPort` 适配器后，M2「发布 → 报名 → 签到 → 听讲 → 评价」全链路可用。

## 一、接口链路（curl）

按顺序执行，每步 `code=0` 才继续。

| # | 动作 | 请求 | 结果 |
|---|---|---|---|
| 1 | 学生报名 | `POST /api/lectures/2010/registrations` | `code=0`，返回 `registrationId=2130572217453379585`，`status=REGISTERED` |
| 2 | 学生自助签到 | `POST /api/checkins` `{"lectureId":2010,"checkinCode":"QC201001"}` | `code=0`（此前为 `40002`） |
| 3 | 主讲人标记听讲 | `PATCH /api/registrations/{id}/attended` | `code=0` |
| 4 | 学生提交评价 | `POST /api/feedbacks` `{"registrationId":...,"score":5}` | `code=0` |

> 说明：讲座 2010 原为 `PUBLISHED` / 12-20，为满足签到时间窗，验证前将 `start_time` 调到 `now-30min`、`end_time` 调到 `now+2h`、`status=3(ONGOING)`。这是验证手段，不改代码。

### 落库结果

```text
registration.status = EVALUATED

status_log（4 条，链路完整）
NULL          → REGISTERED    USER
REGISTERED    → CHECKED_IN    USER
CHECKED_IN    → ATTENDED      ADMIN
ATTENDED      → EVALUATED     USER

checkin_record: lecture_id=2010, checkin_method=1（自助）, operator_id=NULL
feedback: score=5, anonymous=0
```

## 二、异常与越权（评分项 B4 / B3）

| 场景 | 期望 | 实际 |
|---|---|---|
| 已评价的报名单再标记听讲 | 明确提示重复 | `20001 该报名单已标记过听讲，无需重复操作` |
| 重复签到 | 拒绝 | `30002 该讲座你已经签到过了` |
| 重复评价 | 拒绝且提示准确 | `31001 你已经评价过该讲座` |
| 学生查全站签到记录 | 拒绝 | `40004 没有操作权限` |
| 无 token 访问签到记录 | 拒绝 | `40003 未登录或登录已失效` |
| 管理员查签到记录 | 放行 | `code=0, total=8` |

> 「重复评价」原先返回 `31002 听完讲座后才能评价`（先判 `attended()` 导致 EVALUATED 落到该分支），已调整判断顺序，见 `FeedbackService#submit`。

## 三、前端实机验证（Vite dev + Chrome）

| 步骤 | 结果 | 截图 |
|---|---|---|
| 学生 `stu2024001` 登录 | 跳转 `/home`，侧边栏为学生菜单 | — |
| 进入 `/checkin` | 只有「自助签到」卡片，**无**「签到记录」卡片 | `m2-e2e-01-checkin-before.png` |
| 提交 `2010` + `QC201001` | 顶部绿色提示「签到成功」 | `m2-e2e-02-checkin-after.png` |
| 落库校验 | `registration.id=3014 → CHECKED_IN`，`status_log` 新增 `REGISTERED→CHECKED_IN` | — |

前端请求体与后端 DTO 逐字段一致，无需改动：`{lectureId, checkinCode}`、`{registrationId, score, content, anonymous}`。

## 四、统计口径修正

修复前：`totalRegistrations=6 / totalCheckins=7 / attendanceRate=116.67`。
修复后（含本轮新增 1 条报名与 1 条签到）：

```text
讲座数=10  有效报名=11  签到=8  到场率=72.73  均分=4.7

2001 报名2 签到2 100.0
2002 报名2 签到0   0.0
2003 报名2 签到2 100.0
2005 报名1 签到1 100.0
2006 报名2 签到2 100.0
2010 报名2 签到1  50.0
```

各场均 ≤ 100%。修法两层：
1. `StatsMapper` 的签到计数 `JOIN registration` 并按有效报名状态过滤，分子恒为分母子集；
2. seed 中「有签到记录」的报名单状态改为 `CHECKED_IN`，`ARCHIVED` 样本改为无签到的 3013。

## 五、复现命令

```bash
# 后端
cd backend && DB_PORT=3307 SPRING_DATASOURCE_PASSWORD=change_me ./mvnw -o spring-boot:run

# 前端
cd frontend && npm ci && npm run dev
```
