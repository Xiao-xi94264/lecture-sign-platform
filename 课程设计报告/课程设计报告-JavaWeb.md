# 讲座签到与反馈平台后端设计报告

Spring Boot 分层架构 · JWT 鉴权 · 状态机与事务 · 37 个接口

负责人：zjx（组长，账号权限与讲座模块）　参与：lhg（报名与名额）、lqk（签到 / 评价 / 统计）

## 1 项目概述与技术选型

### 1.1 选题与业务闭环

本项目为 T29 讲座签到与反馈平台（lecture-sign-platform），面向校内讲座场景，实现"发布 → 报名 → 签到 → 听讲 → 评价 → 归档"的完整闭环，并针对两个高频异常给出可演示的处理：超员限流（候补队列）与未签到取消（NO_SHOW）。统计侧的核心指标是到场率。

一套代码同时满足 JavaWeb、MVVM、Docker、高级数据库四门课的验收要求，因此后端的设计目标不止"跑通功能"，还包括：分层清晰可讲、状态流转可追溯、越权可拦截、接口可文档化。

### 1.2 技术栈与版本基线

@@CODE@@ 组件            锁定版本            选择理由
@@CODE@@ JDK             17.0.13             全链路统一 17，不引入 21 的语法糖，避免评审环境不一致
@@CODE@@ Spring Boot     3.3.5               提供 Validation、Jackson、优雅停机等开箱能力
@@CODE@@ MyBatis-Plus    3.5.7               固定 3.5.7，禁用 3.5.9+（该版本起 selectBatchIds 等 API 改名）
@@CODE@@ MySQL           8.0.40              交付与容器统一 8.0.40，DDL 只用 8.0 已有特性
@@CODE@@ JJWT            HS256 对称密钥       单体应用无需非对称密钥，密钥低于 32 字节启动即失败
@@CODE@@ BCrypt          Spring Security 提供  只把 BCrypt 当算法工具，不引入整套 Security 过滤链
@@CODE@@ Knife4j         springdoc + knife4j   在线文档，答辩现场可逐接口调

版本基线由组内 env-baseline.md 统一锁定，三人构建行为一致。

### 1.3 工程规模

@@CODE@@ 统计项            数量
@@CODE@@ 后端 Java 文件     107 个
@@CODE@@ 后端代码行数       7624 行
@@CODE@@ 建表脚本           schema.sql 506 行，seed.sql 301 行
@@CODE@@ 数据表             12 张
@@CODE@@ 对外接口           37 个（27 个路径）
@@CODE@@ 错误码             6 段共 38 个（另有 SUCCESS=0）

## 2 数据库设计

### 2.1 表清单与分类

12 张表按职责分为三组，避免把审计表和业务表混在一起讲不清主次。

@@CODE@@ 分组        表名                                              说明
@@CODE@@ 账号权限    sys_user、sys_role                                单角色模型，sys_role 仅作字典表
@@CODE@@ 业务主干    lecture_category、lecture、registration、status_log、checkin_record、feedback   六张表构成主流程
@@CODE@@ 审计与扩展  login_log、operation_log、notification、lecture_material                       审计、通知、资料

需要如实说明的一点：审计与扩展组中 login_log、operation_log、notification、lecture_material 这四张表已完成 DDL 与种子数据，但业务代码尚未接入，属于"表在、链路未通"。这一点在答辩时不隐瞒，也不在报告里把它写成已实现的功能。

### 2.2 关键设计决策

主键采用雪花算法 BIGINT。理由是课程要求"合理设计主键"，而项目要跨三台机器开发，自增主键在合并数据时必然冲突；雪花 ID 由应用侧生成，不依赖数据库，分库分表时也不必改造。代价是 19 位整数超出 JavaScript 安全整数范围，因此 Jackson 全局把 Long 序列化为字符串（见 NFR-08），前端比较主键时也必须按字符串比较。

讲座状态存 int code，报名状态存枚举名。两种风格并存是刻意为之，不是遗漏：lecture.status 存 0～5 的数字码，前端 meta.roles 一类比较按数字走；registration.status 与 status_log.from_status / to_status 存枚举名（VARCHAR(20)），因为报名状态被跨模块手写 SQL 直接读取，存枚举名时 select 出来的结果肉眼可读，排查状态机问题时不必再去查字典表。

唯一键不含 deleted。sys_user 的 uk_username 与 uk_student_no 只建立在业务字段上，逻辑删除后的用户名不可复用。这样历史报名单、签到记录指向的用户标识永远无歧义；代价是"删掉的用户名想再用一次"做不到，这在课程场景下可接受。

### 2.3 约束与索引

@@CODE@@ 约束 / 索引                          作用
@@CODE@@ uk_lecture_user (lecture_id, user_id)  一人一场一单，重复报名在数据库层就被挡住
@@CODE@@ uk_registration (registration_id, deleted)  签到与评价各一条，配合逻辑删除
@@CODE@@ idx_lecture / idx_checkin_time         按讲座查签到、按时间区间统计
@@CODE@@ uk_username / uk_student_no            账号唯一，允许 student_no 有多个 NULL

### 2.4 外键策略

域内用物理外键（registration 到 lecture、status_log 到 registration），保证数据不悬空；跨域只走 Service 或端口，不建物理外键。理由是三个域分属三个人维护，物理外键会把两边的表结构互相锁死，谁改列名都要通知对方，合并时必然互相阻塞。ADR-0002 记录了这一取舍与被否决的方案。

## 3 分层架构与工程规范

### 3.1 包结构按业务域划分

@@CODE@@ 包                  职责
@@CODE@@ auth               注册登录、用户管理、UserLookupAdapter
@@CODE@@ lecture            讲座与分类、状态机、签到码生成
@@CODE@@ registration       报名、候补、审核、定时判定未签到
@@CODE@@ checkin            签到核销、批量核销、标记已听讲
@@CODE@@ feedback           评价提交与列表
@@CODE@@ stats              到场率与总览聚合
@@CODE@@ common             响应体、错误码、异常、拦截器、枚举、上下文、配置
@@CODE@@ health             健康检查，供 K8s 探针使用

每个域内部再分 controller / service / mapper / entity / dto / vo / support，support 放端口适配器与状态机这类"不对外但域内共用"的东西。

### 3.2 三层职责与禁止事项

Controller 只做三件事：接参数、调 Service、包 Result。Service 承担业务规则与事务边界，禁止在 Service 里拼 SQL 字符串。Mapper 只负责数据访问，LectureMapper 甚至没有任何手写 SQL，全部用 LambdaQueryWrapper 表达。

两条硬约束写在类注释里，答辩可当场翻给人看：其一，跨域读取只能调用对方 Service 或端口，禁止注入他人 Mapper、禁止跨域 JOIN；其二，报名状态只能经 RegistrationStateMachine.transit 变更，禁止直接 update registration set status。

### 3.3 Entity / DTO / VO 分离

Entity 与表一一对应，带 @TableLogic 与自动填充的时间字段；DTO 只承载入参并用注解做校验；VO 只承载出参，按页面需要裁剪。以报名为例：Registration 是实体，RegistrationVO 用于列表，RegistrationDetailVO 额外带状态时间线与当前身份可执行的动作，StatusLogVO 是时间线的单条。三者不复用，避免"改一个字段三处受影响"。

### 3.4 统一响应与分页

所有接口返回 Result，结构为 code / msg / data，成功时 code 为 0。分页统一用 PageVO，含 records、total、page、pageSize；入参 page 从 1 起，pageSize 默认 10、上限 100，上限写在校验注解里而不是靠调用方自觉。

### 3.5 配置全部外置

数据源、JWT 密钥、端口全部走环境变量，默认值只用于本机开发。真实密码只放在 .env 与 application-local.yml，两者均已 gitignore；仓库里只可能出现 change_me 这类占位。检查方式是 git grep，能在提交前挡住。

## 4 认证与权限

### 4.1 密码与令牌

密码用 BCrypt 存储，强度保持默认 10，与种子数据的密文前缀一致。登录签发 JWT，算法 HS256，claim 只放 uid、username、role、realName 四项，不含密码与手机号；默认有效期 7200 秒，密钥低于 32 字节时 jjwt 直接抛 WeakKeyException，属于"启动即失败"的设计。

登录失败的处理刻意合并：用户不存在与密码错误统一返回 10001，只有密码正确后才判断账号是否被禁用并返回 10002。这样攻击者无法通过错误码枚举出哪些用户名存在。

### 4.2 拦截器与白名单

@@CODE@@ public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
@@CODE@@     if ("OPTIONS".equalsIgnoreCase(request.getMethod())) return true;   // 预检放行
@@CODE@@     String raw = request.getHeader(headerName);
@@CODE@@     if (raw == null || raw.isBlank()) throw new BizException(ResultCode.UNAUTHORIZED);  // 40003
@@CODE@@     LoginUser user = jwtUtil.parse(stripPrefix(raw));
@@CODE@@     if (user == null) throw new BizException(ResultCode.TOKEN_INVALID);                 // 10003
@@CODE@@     UserContext.set(user);
@@CODE@@     publishToRequest(request, user);
@@CODE@@     return true;
@@CODE@@ }

白名单 11 项：/auth/login、/auth/register、/health、/health/**、/doc.html、/webjars/**、/v3/api-docs/**、/swagger-ui/**、/swagger-resources/**、/favicon.ico、/error。每一项都有存在理由：探针不带 Authorization，拦掉会让 Pod 永远 NotReady、滚动更新卡死；文档页的静态资源被拦则文档打不开；/error 被拦会把真实的 404 与 500 掩盖成 401，排查时被误导。

路径写法有一个容易踩的坑：addPathPatterns 与 excludePathPatterns 里不含 context-path。/api 已由 DispatcherServlet 剥掉，这里写 /auth/login 才匹配得上，写成 /api/auth/login 永远匹配不上，而且不会报错，只是拦不住。

### 4.3 上下文契约

拦截器除了写 ThreadLocal（UserContext），还把 userId、roleCode、role 三个键发布到 request attribute。这是全组唯一的鉴权出口契约：报名域与签到域的 CurrentUserResolver 都按这两个键读取，三个域因此不需要互相依赖对方的上下文类。afterCompletion 里必须清空 ThreadLocal——Tomcat 线程是复用的，漏掉这一步会让下一个请求读到上一个用户的身份，属于越权级漏洞而不是小瑕疵。

### 4.4 接口级权限与水平越权

权限判定放在 Service 层，用 UserContext 判定，不接受前端传入操作人 ID。参数里带操作人等于把越权入口开在参数上。以报名详情为例：只有本人或管理员能查，其他情况抛 20006；取消报名只允许本人。项目早期签到域的 CurrentUserResolver 保留过 X-User-Id / X-User-Role 请求头兜底，持学生 token 加一个请求头即可越权，该解析器已在 4fa884e 删除，签到、评价、统计统一走 common.UserContext。

需要说明一个口径差异：本项目所有异常都由全局处理器转成 Result 返回，HTTP 状态码恒为 200，越权体现为业务码 20006 / 40004 而不是 HTTP 403。评审若要看到 403，需要在网关层映射；本项目选择"业务码优先"，因为前端拦截器是按 code 分支处理的，混用 HTTP 状态反而要多写一套判断。

## 5 业务流程与事务

### 5.1 两个状态机

讲座 6 态：DRAFT(0) → PUBLISHED(1) → CLOSED(2) → ONGOING(3) → FINISHED(4) → ARCHIVED(5)。三条硬规则：不允许回退；允许 PUBLISHED 直接跳到 ONGOING（现实中报名截止与开始常同时发生，强制先点截止会让漏点一次把签到窗口永久锁死）；重复流转视为非法，顺带挡住重复提交。

报名 8 态：WAITLISTED、REGISTERED、CHECKED_IN、ATTENDED、EVALUATED、CANCELLED、NO_SHOW、ARCHIVED。NO_SHOW 是绝对终态，错过签到的讲座不允许复活，否则统计口径被污染；CANCELLED 是终态的唯一例外，用户取消后重新报名时复用原记录改状态，不新插行。

### 5.2 唯一写入口

@@CODE@@ @Transactional(propagation = Propagation.MANDATORY, rollbackFor = Exception.class)
@@CODE@@ public Registration transit(Long registrationId, RegistrationStatus target, Long operatorId,
@@CODE@@                                String operatorType, String remark) {
@@CODE@@     Registration current = registrationMapper.selectById(registrationId);
@@CODE@@     RegistrationStatus from = current.getStatus();
@@CODE@@     if (from == target || !canTransit(from, target))
@@CODE@@         throw new BizException(ILLEGAL_TRANSITION, "非法状态流转：" + textOf(from) + " → " + textOf(target));
@@CODE@@     LambdaUpdateWrapper<Registration> update = Wrappers.<Registration>lambdaUpdate()
@@CODE@@             .eq(Registration::getId, registrationId)
@@CODE@@             .eq(Registration::getStatus, from)      // 带旧状态做条件更新
@@CODE@@             .set(Registration::getStatus, target);
@@CODE@@     if (registrationMapper.update(null, update) == 0)
@@CODE@@         throw new BizException(ILLEGAL_TRANSITION, "报名单状态已被其他请求变更，请刷新后重试");
@@CODE@@     appendLog(registrationId, from, target, operatorId, operatorType, remark);
@@CODE@@     return registrationMapper.selectById(registrationId);
@@CODE@@ }

一次流转同时做三件事：校验合法性、带旧状态做条件更新（并发下被别人改过就更新 0 行，不会写出"从错误状态出发"的流转）、写 status_log。标 MANDATORY 是刻意的——它没有事务就抛异常，从机制上保证不会有人脱离事务调用它，状态与日志永远同生共死。

### 5.3 名额并发：三重防线

名额的语义是 capacity 为 0 或负数表示不限名额；限额时按"占用名额"的报名单计数，WAITLISTED 不占，CANCELLED / NO_SHOW / ARCHIVED 已释放。

@@CODE@@ SELECT COUNT(*) FROM registration
@@CODE@@  WHERE lecture_id = #{lectureId} AND deleted = 0
@@CODE@@    AND status IN ('REGISTERED','CHECKED_IN','ATTENDED','EVALUATED')
@@CODE@@  FOR UPDATE

这是并发串行化点：对 lecture_id 索引区间加 next-key 锁，同一讲座的并发报名被排队，不会出现"两个请求都数到 9 个、容量 10、结果卖出 11 个名额"。配合唯一键 uk_lecture_user（连点两下只是同一条）与状态机的条件更新（不会出现"已取消又被扣一次"），构成三重防线。锁必须在外层事务内取，否则语句结束即释放，等于没加。

取消报名时若原先占着名额，队首候补在同一事务内自动转正；转正失败则整体回滚，不会出现"名额凭空消失"。未签到判定不做补位，否则会出现"讲座都开始了还在放名额"。

### 5.4 事务边界

@@CODE@@ 位置                                    事务标注
@@CODE@@ registration 报名 / 取消 / 转正 / 判未签到   7 处 @Transactional(rollbackFor = Exception.class)
@@CODE@@ checkin 自助签到 / 批量核销 / 标记已听讲     3 处
@@CODE@@ feedback 提交评价                            1 处（评价入库 + 报名单推进状态）
@@CODE@@ RegistrationStateMachine.transit / appendLog 2 处，propagation = MANDATORY
@@CODE@@ LectureServiceImpl                          刻意不标：每个方法最多一次写库
@@CODE@@ AuthServiceImpl                             刻意不标：单条写 + 单条读

"不标"和"漏标"是两件事。讲座与账号的写操作没有跨表原子性需求，标上事务只会多一次连接占用，因此类注释里写明理由，评审问到时能答。

### 5.5 定时任务判定未签到

判定基准是 end_time 小于当前时间，而不是讲座状态——状态是人工点的、会漏点，不能当基准。定时任务每 10 分钟扫一次，只处理最近 24 小时内结束且非 DRAFT 的讲座。窗口刻意收窄：markNoShowByLecture 是"整场 REGISTERED 批量转 NO_SHOW"且没有"已判定"标记，窗口过大会把演示库里的历史报名单当场改坏。

## 6 查询能力

### 6.1 多条件动态分页

讲座列表支持关键字（标题 / 主讲人 / 地点）、状态、开始日期区间、主办方四个条件自由组合。实现用 LambdaQueryWrapper 而不是 XML 的 if 标签，理由是 XML 与 Wrapper 能力重复，两套并存时改一个条件必须想起来改两处。分页由 MyBatis-Plus 分页插件完成，pageSize 上限 100 写在校验注解里。

### 6.2 批量回填避免 N+1

列表要显示主办方姓名，但不做 LEFT JOIN sys_user，而是把这一页涉及的主办方 ID 去重后，经 UserLookupPort 一次性取回姓名，再在内存里回填。端口只返回 UserBrief 这类最小视图，不返回对方 Entity。这样两个域的表结构互不锁死，SQL 也不会随页大小线性增长。

### 6.3 聚合统计与一次口径事故

到场率的定义是签到人数除以有效报名人数，有效报名口径与"占用名额"一致。项目曾算出 116.67% 这种不可能的值：分子直接数 checkin_record 全部签到，分母只数有效报名状态，已归档报名单的签到进了分子却不在分母。修复方式是把签到计数 JOIN registration 并按有效报名状态过滤，使分子恒为分母的子集，数学上不可能超过 100%。修复后实测 70.00%，逐场均不超过 100%。

@@CODE@@ SELECT c.lecture_id AS lectureId, COUNT(*) AS checkinCount
@@CODE@@   FROM checkin_record c
@@CODE@@   JOIN registration r ON r.id = c.registration_id AND r.deleted = 0
@@CODE@@  WHERE c.deleted = 0 AND r.status IN (...有效报名状态...)
@@CODE@@  GROUP BY c.lecture_id

分母为 0 时由 Service 兜底返回 0 而不是抛除零异常，也不返回 null——null 会让前端显示成"暂无数据"，而 0 才是正确语义。

### 6.4 为什么不跨域 JOIN

跨域 JOIN 能让 SQL 更短，但会把两个域的列名变成事实上的公共契约：讲座域改一个列名，报名域的 SQL 静默失效，而且这种失效往往在运行期才暴露。项目选择用端口 + 批量 IN 查询换取域边界，代价是多一次查询，收益是三个人可以并行改代码。

## 7 校验、异常与日志

### 7.1 声明式校验

DTO 上用 @NotNull、@NotBlank、@Size、@Pattern、@Min 等注解声明规则，Controller 参数上加 @Valid。分页上限、签到码格式、评分范围（1～5）、讲座起止时间先后关系都在这一层挡住。校验失败统一返回 40001，并把字段级错误信息用分号拼起来返回给前端，前端直接弹提示。

### 7.2 全局异常处理

@@CODE@@ 异常类型                              处理方式
@@CODE@@ BizException                          可预期业务异常，记 warn，返回其自带 code 与 msg
@@CODE@@ MethodArgumentNotValidException      @Valid 校验失败，聚合字段错误，40001
@@CODE@@ BindException / ConstraintViolation  表单与参数校验失败，40001
@@CODE@@ HttpMessageNotReadableException      请求体格式错误，40001
@@CODE@@ HttpRequestMethodNotSupported        方法不支持，40006
@@CODE@@ NoResourceFoundException             路径不存在，40005
@@CODE@@ Exception                             兜底，记 error 并打完整堆栈，返回 40002

原则是对外只暴露 Result，绝不把堆栈、SQL 语句、类名返回给前端。堆栈只写日志。这也是评分表"异常处理"一栏的判分点。

### 7.3 错误码分段

@@CODE@@ 段        归属                    示例
@@CODE@@ 0         成功                    —
@@CODE@@ 400xx     通用（zjx）             40001 参数校验失败、40003 未登录、40004 无权限
@@CODE@@ 10xxx     账号权限与讲座（zjx）    10001 用户名或密码错误、11002 讲座状态不允许该操作
@@CODE@@ 20xxx     报名与名额（lhg）        20003 重复报名、20005 名额已满、20006 无权操作
@@CODE@@ 30xxx     签到核销（lqk）          30001 签到码无效、30003 不在签到时间窗
@@CODE@@ 31xxx     评价（lqk）              31002 未听讲不能评价
@@CODE@@ 32xxx     统计（lqk）              32001 时间范围不合法

三人各占一段、只在自家段位末尾追加，Git 的行级合并几乎不会冲突。报名域的错误码在 RegistrationErrorCodes 与 ResultCode 两处定义，目前取值一致，这是一处已知的重复（R-01），收敛方案已列为待办。

### 7.4 日志纪律

关键写操作打 info 日志并带 id 与操作人；业务异常记 warn 不打堆栈；未知异常记 error 打完整堆栈。日志里不打印密码、令牌与完整请求体。MyBatis 的 SQL 日志走 slf4j 而不是 StdOutImpl，容器里不会刷屏。

## 8 接口与文档

### 8.1 接口分布

@@CODE@@ 模块            接口数    代表接口
@@CODE@@ 账号与权限      8         POST /auth/login、GET /users、PATCH /users/{id}/status
@@CODE@@ 讲座            6         GET /lectures、PATCH /lectures/{id}/status
@@CODE@@ 讲座分类        4         GET /categories、DELETE /categories/{id}
@@CODE@@ 报名            9         POST /lectures/{lectureId}/registrations、PATCH /registrations/{id}/promote
@@CODE@@ 签到            4         POST /checkins、POST /checkins/batch
@@CODE@@ 评价            2         POST /feedbacks、GET /feedbacks
@@CODE@@ 统计            3         GET /stats/attendance-rate、GET /stats/overview
@@CODE@@ 运维            1         GET /health

合计 37 个，超出课程要求的 25 个。后端 context-path 统一为 /api，控制器上不重复写 /api。

### 8.2 在线文档与离线快照

Knife4j 挂在 /api/doc.html，答辩现场可直接按接口调。除此之外，项目在 2026-12-10 从集群内经 Ingress 拉取了一次 /api/v3/api-docs，落成 docs/api-doc/openapi.json（27 个路径 / 37 个操作），作为离线快照随仓库提交。这样即使现场环境起不来，评审也能看到完整接口定义。

### 8.3 测试集合

docs/api-test 下按域维护 http 集合，覆盖主流程、异常分支、越权三类用例，可直接在 IDEA 里按文件运行，也可导入 Apifox 作为集合演示。

## 9 测试与验收

### 9.1 验收用例

@@CODE@@ 编号    类型  场景                                期望
@@CODE@@ UC-01   P     学生注册后登录                        code=0，返回 token 与 roleCode=1
@@CODE@@ UC-02   P     主办方创建讲座并发布                  状态 0→1，返回 8 位签到码
@@CODE@@ UC-03   P     报名有名额的讲座                      REGISTERED，占用名额
@@CODE@@ UC-04   P     报名名额已满的讲座                    WAITLISTED，队号加一
@@CODE@@ UC-05   P     已报名用户取消，队首转正              CANCELLED 与 REGISTERED 同事务完成
@@CODE@@ UC-06   P     核销签到→标记已听讲→提交评价          每步都有 status_log
@@CODE@@ UC-07   E     报名草稿或已结束讲座                  20004
@@CODE@@ UC-08   E     重复报名同一讲座                      20003
@@CODE@@ UC-09   A     学生调用某讲座报名列表                20006
@@CODE@@ UC-10   A     学生取消他人报名                      20006
@@CODE@@ UC-11   A     注册请求体携带 roleCode=3             落库仍为 1，服务端忽略该字段
@@CODE@@ UC-12   A     无 token 或篡改 token                 40003 / 10003
@@CODE@@ UC-13   E     讲座状态回退（PUBLISHED→DRAFT）       11002
@@CODE@@ UC-14   E     讲座结束后未签到                      转 NO_SHOW，且不补位

### 9.2 实测结果

全链路端到端实测（2026-12-09）：学生经 Ingress 提交评价，四个步骤（报名 → 自助签到 → 标记听讲 → 提交评价）全部 code=0，报名单终态 EVALUATED，status_log 四条完整，其中评价那一步的 operator_type 为 USER。测试数据在验证后精确回滚，未污染演示库。

与 K8s 侧联调时还验证了一件事：接口在容器内、经 Ingress、带真实 JWT 的情况下行为与本地一致，说明鉴权与转发链路没有隐藏耦合。

### 9.3 已知缺陷与限制

@@CODE@@ 编号    问题                                              处理
@@CODE@@ R-01    20xxx 错误码在 ResultCode 与 RegistrationErrorCodes 两处定义   已对齐取值并加注释，收敛列为待办
@@CODE@@ R-06    登录接口无失败次数限制                            课程范围内接受，报告中列为已知限制
@@CODE@@ R-07    批量核销的"部分成功"语义不成立（内层异常会把外层事务标记 rollback-only）   靠写前充分前置校验规避，彻底修法是每条拆 REQUIRES_NEW
@@CODE@@ R-09    跨模块用户只读端口未就绪，部分 VO 的 userName 恒为 null         VO 与 Service 注释均已注明，属可选增强

另有四张表（login_log、operation_log、notification、lecture_material）已建表但代码未接入，见 2.1。

## 10 三人分工

@@CODE@@ 成员   负责模块                                   主要文件
@@CODE@@ zjx    账号权限、讲座与分类、公共层、部署清单      auth/*、lecture/*、common/*、health、k8s 清单、pom.xml
@@CODE@@ lhg    报名与名额、候补、状态机、定时判定          registration/*、RegistrationStateMachine、RegistrationNoShowJob
@@CODE@@ lqk    签到核销、评价、统计                        checkin/*、feedback/*、stats/*

共享文件（Result、GlobalExceptionHandler、JwtInterceptor、request.js、router/index.js、pom.xml、compose.yaml、schema.sql）各自有唯一 owner，其他人只提 comment。这条规矩写进组内约定，是为了避免合并时悄悄丢代码。

## 附录 A 关键类索引

@@CODE@@ 文件                                              说明
@@CODE@@ common/result/Result.java                       统一响应体，code / msg / data
@@CODE@@ common/result/ResultCode.java                  错误码枚举，六段分属三人
@@CODE@@ common/exception/GlobalExceptionHandler.java   七类异常统一转 Result
@@CODE@@ common/interceptor/JwtInterceptor.java        取 token、校验、写上下文
@@CODE@@ common/context/UserContext.java               ThreadLocal 登录态，afterCompletion 清空
@@CODE@@ registration/service/RegistrationStateMachine.java  报名状态唯一写入口
@@CODE@@ lecture/support/LectureStateMachine.java      讲座状态唯一写入口
@@CODE@@ registration/mapper/RegistrationMapper.java   名额统计与候补队首的行锁查询
@@CODE@@ stats/mapper/StatsMapper.java                 到场率与总览聚合
@@CODE@@ lecture/support/LectureQueryAdapter.java      报名域读取讲座信息的端口实现

## 附录 B 与评分表的对应关系

@@CODE@@ 评分项                          分值    本报告对应小节
@@CODE@@ B1 需求与数据库设计             8      第 1、2 章
@@CODE@@ B2 分层与工程规范               8      第 3 章
@@CODE@@ B3 认证与权限                   8      第 4 章
@@CODE@@ B4 业务流程与事务               10     第 5 章
@@CODE@@ B5 查询能力                     8      第 6 章
@@CODE@@ B6 校验异常日志文档             8      第 7、8 章

## 附录 C 截图说明

本报告的截图清单见 课程设计报告/截图清单.md 的 A 组，共 16 张，逐条标注了对应小节、文件名与判据。正文不预埋"此处插图"占位，是因为截图尚未采集时占位会让人误以为已经交付；采集完成后按清单插入，文件名与清单一一对应。

需要说明：本项目证据以命令与接口文本输出为主，截图是补充而不是唯一凭据。文本可 diff、可复算、可重跑，截图无法校验且易被质疑拼接，因此凡是能用文本说明的验收点，一律以文本留证。
