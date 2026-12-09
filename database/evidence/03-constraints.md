# 03 主键 / 外键 / 约束 —— 实测证据

| 项 | 值 |
|---|---|
| 采集时间 | 2026-12-09 23:55 |
| 采集人 | zjx（组长） |
| 复现命令 | `mysql -h 127.0.0.1 -u lsp --database=LectureSignPlatform --force -N -r < database/evidence/03-constraints.sql` |
| 原始输出 | `03-constraints-result.txt`（17 条预期错误全部命中，0 条意外错误） |
| 结果统计 | `1452` × 8（外键）· `1062` × 7（唯一键）· `3819` × 2（CHECK） |

> `--force` 是必须的：不加时第一条报错会中断脚本，后面的演示一条都跑不到。

## 一、主键：雪花 ID 与 JS 精度

```
实际雪花 ID 示例
2130687305897496578	19	1     ← 业务数据：19 位，超过 JS 安全整数
1001990	7	0                 ← seed：手写 7 位 id
1001989	7	0
```

- 雪花 ID 是 64 位有符号整数，本项目实测已到 **19 位**。
- JS 的 `Number` 是 IEEE-754 双精度，安全整数上限 `2^53-1 = 9007199254740991`（**16 位**）。
- `2130687305897496578` 超限，`JSON.parse` 会读成 `2130687305897496600` —— **末位被静默改掉**。
  这不是"显示不好看"，是"前端按 id 刷新详情时会打到另一条记录"。
- 处置：`common/config/JacksonConfig` 把 `Long` 全局序列化为字符串，前端拿到的 `id` / `total` /
  `lectureCount` 全是字符串。前端做算术前必须 `Number()`（`LectureList.vue` 里对 `total` 就是这么处理的）。

**为什么 seed 用手写 id、业务数据用雪花**：seed 要给 `lecture.organizer_id`、
`registration.lecture_id` 等字段写死引用，手写 1001~1010 / 2001~2010 才能人眼核对；
真实业务数据走雪花，避免多实例部署时自增主键冲突。两套并存是有意的，不是不一致。

## 二、物理外键：8 个，逐个撞 1452

| # | 约束 | 子表.列 → 父表.列 | 结果 | 删除策略 |
|---|---|---|---|---|
| FK1 | `fk_lecture_category` | `lecture.category_id` → `lecture_category.id` | `1452` | SET NULL |
| FK2 | `fk_status_log_registration` | `status_log.registration_id` → `registration.id` | `1452` | CASCADE |
| FK3 | `fk_login_log_user` | `login_log.user_id` → `sys_user.id` | `1452` | SET NULL |
| FK4 | `fk_operation_log_user` | `operation_log.operator_id` → `sys_user.id` | `1452` | SET NULL |
| FK5 | `fk_notification_user` | `notification.user_id` → `sys_user.id` | `1452` | CASCADE |
| FK6 | `fk_notification_lecture` | `notification.lecture_id` → `lecture.id` | `1452` | CASCADE |
| FK7 | `fk_material_lecture` | `lecture_material.lecture_id` → `lecture.id` | `1452` | CASCADE |
| FK8 | `fk_material_uploader` | `lecture_material.uploader_id` → `sys_user.id` | `1452` | SET NULL |

典型错误原文：

```
ERROR 1452 (23000): Cannot add or update a child row: a foreign key constraint fails
(`lecturesignplatform`.`lecture`, CONSTRAINT `fk_lecture_category`
 FOREIGN KEY (`category_id`) REFERENCES `lecture_category` (`id`)
 ON DELETE SET NULL ON UPDATE CASCADE)
```

**对照组**：把父行换成真实值（`lecture_id=2001, uploader_id=1002`）后插入成功
`ROW_COUNT()=1`。这一步是必要的——否则"报错了"可能只是别的原因（见下方踩坑），
只有"同一条语句只改父 id 就成功"才能证明失败原因确实是外键。

> **踩坑记录**：首版脚本没加 `SET NAMES utf8mb4`，对照组报的是
> `ERROR 1406 Data too long for column 'name'` —— 中文被按 latin1 二次编码，字节数翻倍。
> 约束演示脚本必须先声明字符集，否则会把"编码问题"误判成"约束不生效"。

### 删除策略为什么分两种

- **CASCADE**（业务从属）：报名单没了，它的 `status_log` 没有独立意义；讲座删了，
  它的通知/资料也失去主体。保留孤儿行只会让统计口径变脏。
- **SET NULL**（主体弱关联）：用户被删不该把登录日志一起删（审计要求保留），
  分类被删不该把讲座一起删（讲座是业务主数据）。外键把 `category_id` 置 NULL，
  讲座退化成"未分类"而不是消失。

### ON DELETE SET NULL 实测

```
插入分类 999000000000000010 + 讲座 999000000000000011（category_id 指向该分类）
删除前：999000000000000011 | 999000000000000010
DELETE FROM lecture_category WHERE id = 999000000000000010;
删除后：999000000000000011 | NULL | 讲座还在，分类被置 NULL
```

**注意这和应用层的行为故意不同**：`CategoryServiceImpl#delete` 在"分类下还有讲座"时
直接返回 `11006` 拒绝。数据库的 `SET NULL` 是最后一道兜底，不是业务路径——
业务上不允许"点删除把别人讲座的分类悄悄改掉"，所以有讲座时必须先迁移。

## 三、唯一键：7 个，逐个撞 1062

| # | 约束 | 说明 | 错误原文关键片段 |
|---|---|---|---|
| UK1 | `registration.uk_lecture_user(lecture_id, user_id)` | 一人一讲座一条报名 | `Duplicate entry '3001-1003'` |
| UK2 | `checkin_record.uk_registration(registration_id, deleted)` | 一条报名一次有效签到 | `Duplicate entry '3002-0'` |
| UK3 | `feedback.uk_registration(registration_id, deleted)` | 一条报名一次有效评价 | `Duplicate entry '3007-0'` |
| UK4 | `sys_user.uk_username` | 登录名唯一 | `Duplicate entry 'admin'` |
| UK5 | `sys_user.uk_student_no` | 学号唯一（允许多 NULL） | `Duplicate entry '2024001'` |
| UK6 | `lecture_category.uk_code` | 分类编码唯一 | `Duplicate entry 'TECH'` |
| UK7 | `sys_role.uk_role_code` | 角色码唯一 | `Duplicate entry '1'` |

### `uk_registration` 为什么把 `deleted` 放进唯一键

`(registration_id, deleted)` 而不是 `(registration_id)`：
一条报名的签到记录被**逻辑删除**后，允许重新签到——否则删除只是把历史行改成 `deleted=1`，
唯一键仍被占用，用户永远无法再签。放进 `deleted` 之后，语义精确变成
**"同一报名最多一条未删除记录"**，`deleted=1` 的历史行可以有多条（保留审计痕迹）。

`uk_username` / `uk_student_no` 则**故意不含** `deleted`：用户名/学号是身份标识，
逻辑删除后不可被复用，否则历史报名单、历史签到记录会指向歧义（同一个学号对应两个不同的人）。
**同样是唯一键，一个含 deleted 一个不含，取决于"这个字段是身份还是流水"**——答辩时按这个口径解释。

## 四、CHECK 约束：评分 1~5

```
score=6 → ERROR 3819 (HY000): Check constraint 'chk_feedback_score' is violated.
score=0 → ERROR 3819 (HY000): Check constraint 'chk_feedback_score' is violated.
score=5 → ROW_COUNT()=1（合法）
```

只测 `6` 不够：`0` 也应被拒（下边界），`5` 必须通过（上边界）。
**"越界拦、边界放"两个方向都测到，才算证明约束正确**，否则约束写成 `score < 6`
（漏了下界）也会"看起来能用"。

## 五、跨域为什么只有逻辑外键（ADR-0002）

| 关系 | 类型 | 原因 |
|---|---|---|
| `registration.lecture_id` → `lecture.id` | **逻辑** | 报名域与讲座域不同 owner；建物理外键会让"父表还没建好"阻塞对方开发 |
| `registration.user_id` → `sys_user.id` | **逻辑** | 同上 |
| `checkin_record.registration_id` → `registration.id` | **逻辑** | 签到域不依赖报名域的表结构 |
| `feedback.registration_id` → `registration.id` | **逻辑** | 同上 |
| 上述 8 个域内关系 | **物理** | 同一 owner、同一分片，一致性可由数据库兜底 |

代价是真实存在的，如实承认：跨域一致性靠**应用层端口**（`RegistrationReadPort` /
`RegistrationTransitionPort`）+ 定时对账，没有数据库强约束兜底。收益是三人可以并行开发、
任一域改表结构不会让对方编译失败。这个取舍写在 `docs/adr/0002` 里，不是"忘了加"。

## 六、清理结果

脚本末尾按固定 ID 段（`999000000000000000 ~ 999000000000000999`）清理，实测残留全为 0：

```
lecture 0 | sys_user 0 | feedback 0 | checkin 0 | material 0 | category 0
```

固定 ID 段的意义：演示数据可被精确定位和删除，不会和业务数据混在一起；
脚本可重复执行，每次跑完库都是干净的。
