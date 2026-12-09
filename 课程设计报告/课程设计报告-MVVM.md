# 讲座签到与反馈平台前端设计报告

Vue 3 组合式 API · 组件化与插槽 · 路由守卫 · Pinia 状态管理 · Axios 统一封装

负责人：lhg（报名与名额模块）　参与：zjx（账号与讲座）、lqk（签到 / 评价 / 统计）

## 1 项目概述与技术选型

### 1.1 前端定位

前端是讲座签到与反馈平台的唯一用户入口，承载三类角色的全部操作：学生浏览讲座、报名、签到、评价；主办方发布讲座、看报名单、核销签到、看统计；管理员管理用户与全站数据。后端提供 37 个接口，前端不承担业务判定，但必须让"能做什么"在界面上有清晰可见的表达——权限不同，菜单与按钮就不同。

### 1.2 技术栈

@@CODE@@ 组件              锁定版本    用途
@@CODE@@ Vue               3.5.13     组合式 API，script setup 写法
@@CODE@@ Vite              5.4.11     开发服务器与生产构建
@@CODE@@ Vue Router        4.4.5      嵌套路由、动态路由、前置守卫
@@CODE@@ Pinia             2.2.6      状态管理
@@CODE@@ pinia-plugin-persistedstate  4.1.1   界面状态持久化
@@CODE@@ Element Plus      2.8.8      表单、表格、弹窗、分页等基础组件
@@CODE@@ Axios             1.7.9      统一请求实例
@@CODE@@ ECharts           5.5.1      统计页图表
@@CODE@@ Node              22.22.2    engines 字段锁定 22.x，配 .nvmrc

### 1.3 工程规模

@@CODE@@ 统计项        数量
@@CODE@@ 视图文件      12 个（11 个路由页面 + 1 个表单弹窗）
@@CODE@@ 复用组件      7 个
@@CODE@@ api 模块      8 个（含 request 封装）
@@CODE@@ Pinia store   2 个（user、app）
@@CODE@@ 路由模块      6 个（按业务域拆分）
@@CODE@@ 前端代码      41 个文件、5061 行

## 2 工程结构与组件化

### 2.1 目录结构

@@CODE@@ 目录            职责
@@CODE@@ api/            每个业务域一个模块，全部基于统一的 request 实例
@@CODE@@ components/     7 个跨页面复用组件
@@CODE@@ layout/         主框架 MainLayout，侧边菜单 + 顶栏 + 内容区
@@CODE@@ router/         路由汇总与守卫；modules/ 下按域拆分的业务路由
@@CODE@@ stores/         Pinia：user（登录态）、app（界面状态）
@@CODE@@ utils/          auth.js，token 与用户信息的本地读写
@@CODE@@ views/          页面，按业务域再分子目录
@@CODE@@ styles/         全局样式与变量

这个划分对应的是一条硬规则：新增页面只改自己域的 views 与 router/modules，不动共享文件。共享文件（request.js、router/index.js、MainLayout.vue）各有唯一 owner。

### 2.2 七个复用组件与契约

@@CODE@@ 组件                props 要点                                  emits / 插槽
@@CODE@@ SearchBar           字段配置数组，生成筛选表单                  emit search、reset；extra 具名插槽；defineExpose getPayload
@@CODE@@ StatusTag           按业务状态映射颜色，kind 切换两套字典       无
@@CODE@@ PaginationTable     列配置、数据、total、三态                   emit update:page、update:pageSize、change、retry；列用具名插槽
@@CODE@@ FormDialog          模式（新增 / 编辑）、标题、提交中状态        emit update:modelValue、submit、closed；默认插槽放表单
@@CODE@@ StatCard            数值、标题、环比                          无
@@CODE@@ EmptyState          空 / 加载 / 错误三态                       默认插槽自定义文案
@@CODE@@ FeedbackPanel       讲座 ID，自包含列表与提交表单              无

组件的通信原则是"父传子用 props、子传父用 emits、结构差异用插槽"，不使用事件总线，也不让子组件直接改父组件的数据。PaginationTable 的列通过具名插槽渲染，页面不需要为每个列表再写一遍表格骨架；FormDialog 的 mode 控制标题，新增与编辑复用同一个弹窗，避免了两个几乎一样的表单文件。

### 2.3 页面与组件的关系

评价不单独建页面，而是以 FeedbackPanel 挂在讲座详情页，因为它脱离讲座上下文没有意义；讲座表单也不是路由页，由列表页与详情页用 v-model 调起。这样 11 个路由页面就能覆盖全部功能，菜单不会因为"表单也算一页"而变长。

### 2.4 大页面的实际情况

评分口径里有一条"无 300 行以上巨型页面"，本项目没有完全做到，如实记录：

@@CODE@@ 文件                                行数    说明
@@CODE@@ views/lecture/LectureDetail.vue     445    详情 + 报名 + 状态流转 + 内嵌评价面板 + 取消报名
@@CODE@@ views/lecture/LectureList.vue       400    筛选 + 表格 + 分页 + 新建 / 编辑弹窗
@@CODE@@ views/lecture/LectureForm.vue       328    表单字段多，含校验规则
@@CODE@@ views/registration/WaitlistManage.vue 310  候补队列 + 转正 + 批量判定

四个文件超过 300 行，但其中大部分是模板结构而非逻辑代码。已做的缓解是：可复用的部分都已抽成组件（表格、筛选、状态标签、空态、评价面板），页面里剩下的是"这个页面独有的编排"。若要进一步拆，LectureDetail 可拆出报名操作区与状态流转区两个子组件，这是明确的后续改进项，不在本次交付内。

## 3 路由与守卫

### 3.1 路由自动汇总

@@CODE@@ const businessRoutes = Object.values(
@@CODE@@   import.meta.glob('./modules/*.js', { eager: true })
@@CODE@@ ).flatMap((mod) => mod.default || [])

三个人都要加自己的页面，如果都往 router/index.js 里塞，合并必然冲突。所以业务路由按业务域拆到 router/modules 下（auth、lecture、registration、checkin、feedback、stats 六个文件），这个文件用 Vite 的 import.meta.glob 自动收集。新增页面只需要在自己的模块文件里加一项，不改共享文件——这条约定在三个人的分支并行开发时省掉了大量冲突处理。

### 3.2 嵌套路由与动态路由

主框架是嵌套路由：根路径 / 指向 MainLayout，业务页面作为它的 children 渲染在内容区，切换页面时侧边菜单与顶栏不重新挂载。讲座详情用动态路由 /lectures/:id，报名详情用 /registrations/:id，两者都标 hidden，不进菜单但可直接访问、可刷新、可分享链接。

路径统一用复数形式（/lectures 而不是 /lecture）。这不是美观问题：报名页里已有 router.push 到 /lectures/ 加 id 的跳转，前端路由若改成另一种写法，两处必然对不上，留下死链。

### 3.3 懒加载

所有页面组件都用动态 import 引入，构建时按路由切分为独立 chunk，首屏只加载登录页与主框架。配合 Vite 的 manualChunks，第三方库再单独拆包，避免单个文件过大。

### 3.4 前置守卫

@@CODE@@ router.beforeEach((to, from, next) => {
@@CODE@@   document.title = to.meta?.title ? to.meta.title + ' · 讲座签到与反馈平台' : '讲座签到与反馈平台'
@@CODE@@   const userStore = useUserStore()
@@CODE@@   const isPublic = to.meta?.public || WHITE_LIST.includes(to.path)
@@CODE@@   if (!userStore.token && !isPublic) return next({ path: '/login', query: { redirect: to.fullPath } })
@@CODE@@   if (userStore.token && to.path === '/login') return next({ path: '/home' })
@@CODE@@   const allowRoles = to.meta?.roles
@@CODE@@   if (allowRoles && allowRoles.length && !allowRoles.includes(Number(userStore.roleCode))) {
@@CODE@@     return next({ path: '/home' })
@@CODE@@   }
@@CODE@@   next()
@@CODE@@ })

守卫做四件事：写页面标题、拦未登录、拦已登录访问登录页、按 meta.roles 拦越权路由。未登录跳转时把 to.fullPath 放进 query，登录成功后回到原页，而不是一律回工作台——评审现场点"我的报名"被踢出去再登录，回来后应该还在"我的报名"。

### 3.5 404 与兜底

catch-all 路由 /:pathMatch(.*)* 指向 NotFound 页，匹配所有未定义路径。配合 Nginx 的 try_files 兜底，直接访问一个不存在的子路径会先由服务器返回 index.html，再由前端路由判定为 404，而不是在服务器层给出一个裸 404 页面。

### 3.6 前端守卫不能替代后端校验

这一条必须讲清楚：守卫只负责"看不见按钮、点不进页面"，它拦不住直接用工具调接口的人。因此后端对每个接口都独立校验权限，前端被绕过后，接口仍会返回 20006 或 40004。项目里曾有签到域保留请求头身份兜底的实现，持学生 token 加一个请求头即可越权，该实现已删除。前端守卫与后端校验是两道独立的门，不能拿前者替代后者。

## 4 状态管理

### 4.1 user store

@@CODE@@ export const useUserStore = defineStore('user', {
@@CODE@@   state: () => ({ token: getToken(), userInfo: getStoredUserInfo() }),
@@CODE@@   getters: { isLogin, roleCode, roleName, nickname, userId },
@@CODE@@   actions: { login, fetchCurrentUser, resetAuth, logout }
@@CODE@@ })

state 初始化时不是空值，而是主动从 localStorage 读一次，这是"刷新不掉登录"的关键。getters 把角色码、角色名、昵称统一收口，页面里不再各处写 userInfo?.roleCode 这样的取值。login 成功后同时写 state 与 localStorage；logout 先通知后端，无论成功失败都清本地，因为后端不可用时用户也应该能退出。

### 4.2 为什么 token 不放 Pinia 的 persist

token 单独存在 localStorage（utils/auth.js），不放进 Pinia 的持久化插件。原因是 Axios 的请求拦截器在 Pinia 实例初始化之前就可能被调用（比如首屏守卫里触发的一次请求），此时 store 还没挂载，从 store 读 token 会拿到 undefined。把 token 放在一个不依赖框架生命周期的存储里，拦截器随时能读到。

### 4.3 app store

@@CODE@@ export const useAppStore = defineStore('app', {
@@CODE@@   state: () => ({ sidebarCollapsed: false }),
@@CODE@@   actions: { toggleSidebar() { this.sidebarCollapsed = !this.sidebarCollapsed } },
@@CODE@@   persist: { key: 'lsp_app', storage: localStorage, pick: ['sidebarCollapsed'] }
@@CODE@@ })

app store 只放界面状态，当前只有侧边栏折叠。用 persist 的 pick 只持久化这一个字段，避免把临时状态一起写进 localStorage。

### 4.4 状态与权限的联动

侧边菜单不是写死的数组，而是从路由表推导出来：遍历 MainLayout 的 children，取 meta.title 与 meta.group，按 meta.roles 过滤当前角色，再按 group 分组。这样"学生看不到统计页"不是靠在菜单里删一项，而是与路由权限共用同一份 meta 数据——加一条路由，菜单自动出现；改一次 roles，菜单与守卫同时生效，不会出现"菜单里没有但地址能进"的错位。

## 5 网络层封装

### 5.1 实例与基础配置

@@CODE@@ const request = axios.create({
@@CODE@@   baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
@@CODE@@   timeout: 15000,
@@CODE@@   headers: { 'Content-Type': 'application/json;charset=utf-8' }
@@CODE@@ })

baseURL 默认是相对路径 /api，开发时由 Vite proxy 转发到 8080，生产时由 Nginx 反代到后端 Service。前端代码里没有任何一处写死 localhost:8080，这是能在容器与集群里跑通的前提。

### 5.2 请求拦截

请求拦截器读 token 并加 Authorization: Bearer 头。页面不需要关心这件事，也不需要每个 api 函数手动传 token。

### 5.3 响应拦截

@@CODE@@ request.interceptors.response.use((response) => {
@@CODE@@   const body = response.data
@@CODE@@   if (!body || typeof body.code === 'undefined') return body
@@CODE@@   if (body.code === SUCCESS_CODE) return body.data          // 剥掉 Result 外壳
@@CODE@@   if (UNAUTHORIZED_CODES.includes(body.code)) { redirectToLogin(); return Promise.reject(...) }
@@CODE@@   ElMessage.error(body.msg || '请求失败'); return Promise.reject(...)
@@CODE@@ })

后端所有接口统一返回 Result（code / msg / data），这里把壳剥掉，业务代码里 await getLectureList() 拿到的直接就是 data，不用每处写 res.data.data。失败处理也统一在这里做，业务代码不重复写 try/catch 加错误提示，只在需要额外分支时（比如名额已满自动转候补）才 catch。

两个细节值得一提。第一，UNAUTHORIZED_CODES 收录 40003（未登录）与 10003（凭证无效）两个码：后端把语义分开了，前端处理方式相同，两个都要收，改动其中一侧必须同步另一侧。第二，并发请求同时失效时会连续弹多次提示、连续跳多次登录页，因此用 redirecting 标志做去抖；跳转用动态 import 引入 router，避免 request.js 与 router 形成循环依赖。

### 5.4 开发与生产的两套代理

开发环境用 Vite 的 server.proxy，把 /api 原样转发到 http://127.0.0.1:8080，不做 rewrite，因为后端 context-path 就是 /api。生产环境用 Nginx 的 location /api/ 反代，且后端地址写成变量 + resolver，让域名在请求时解析：

@@CODE@@ resolver 127.0.0.11 valid=10s ipv6=off;
@@CODE@@ set $backend "http://lecture-sign-platform-backend:8080";
@@CODE@@ location /api/ { proxy_pass $backend; }

如果直接写 proxy_pass http://服务名:8080，Nginx 会在启动阶段解析域名，后端 Service 还没 apply 或正在滚动重启时，前端容器会直接 CrashLoopBackOff。改成变量加 resolver 之后变为请求时解析，后端晚起也能自愈。

### 5.5 api 模块

@@CODE@@ 模块       覆盖接口
@@CODE@@ auth.js    登录、注册、当前用户、改资料、改密码、退出
@@CODE@@ lecture.js 讲座列表、详情、增删改、状态流转；分类四个接口
@@CODE@@ registration.js  报名、取消、我的报名、报名详情、审核、转正、候补、未签到
@@CODE@@ checkin.js 签到、批量核销、签到记录、标记已听讲
@@CODE@@ feedback.js 提交评价、评价列表
@@CODE@@ stats.js   到场率、单场统计、总览
@@CODE@@ category.js 分类独立成模块，供讲座表单调用

## 6 页面功能与交互

### 6.1 页面清单

@@CODE@@ 页面            路径                    可见角色
@@CODE@@ 登录            /login                  公开
@@CODE@@ 工作台          /home                   1 / 2 / 3
@@CODE@@ 讲座列表        /lectures               1 / 2 / 3
@@CODE@@ 讲座详情        /lectures/:id           1 / 2 / 3
@@CODE@@ 我的报名        /registrations          1 / 2 / 3
@@CODE@@ 报名详情        /registrations/:id      1 / 2 / 3
@@CODE@@ 候补与名额      /waitlist               2 / 3
@@CODE@@ 签到核销        /checkin                1 / 2 / 3
@@CODE@@ 统计            /stats                  2 / 3
@@CODE@@ 个人中心        /profile                1 / 2 / 3
@@CODE@@ 404             /:pathMatch(.*)*        公开
@@CODE@@ 讲座表单        ——（弹窗，非路由）      2 / 3

### 6.2 三角色差异

@@CODE@@ 能力                    学生      主办方      管理员
@@CODE@@ 侧边菜单条数            4 项      6 项        6 项
@@CODE@@ 讲座列表的"新建"按钮     不可见    可见        可见
@@CODE@@ 讲座详情看签到码        不可见    本人讲座可见  可见
@@CODE@@ 状态流转按钮            不可见    本人讲座可见  可见
@@CODE@@ 报名 / 取消报名          可见      可见        可见
@@CODE@@ 候补管理与转正          不可见    可见        可见
@@CODE@@ 批量核销与标记听讲       不可见    可见        可见
@@CODE@@ 统计页                  不可见    可见        可见

差异只由两处驱动：路由 meta.roles 决定菜单与能否进页面，页面内用角色码或后端下发的可执行动作决定按钮是否渲染。签到码这类敏感字段不只在前端隐藏，后端对学生的响应里就直接返回 null——前端隐藏只是不显示，后端不返回才是真的不给。

### 6.3 主流程走查

学生侧：登录 → 讲座列表筛选 → 详情页报名成功（名额满时提示已进候补并显示队号）→ 讲座开始后凭签到码自助签到 → 标记听讲后在详情页提交评价。主办方侧：创建讲座（草稿）→ 发布（生成 8 位签到码）→ 看报名单 → 批量核销 → 标记听讲 → 统计数据更新。

每一步的界面状态都由后端返回的状态驱动，前端不自己推断"下一步该是什么"。报名详情页的时间线直接渲染 status_log，操作人、时间、备注都能看到，这也是"状态流转可追溯"在界面上的呈现。

### 6.4 三态、防重复与校验

列表页统一实现三态：加载中、空数据、错误。空态用 EmptyState，错误态整体替换为一个可重试的结果页而不是留一张空表格——留空表格会让人以为是"没有数据"而不是"请求失败"。提交类按钮统一绑 loading 并配合防抖（提交中再次点击直接 return），避免连点产生两条报名或两次核销。表单校验在 Element Plus 的 rules 上声明，错误信息就地显示，不弹全局提示。

## 7 构建与部署

### 7.1 构建与分包

@@CODE@@ manualChunks(id) {
@@CODE@@   if (id.includes('echarts') || id.includes('zrender')) return 'echarts'
@@CODE@@   if (id.includes('element-plus')) return 'element'
@@CODE@@   if (id.includes('/vue/') || id.includes('vue-router') || id.includes('/pinia/')) return 'vue'
@@CODE@@ }

用函数形式而不是对象形式，是因为对象形式在"暂时没引用该库"时会生成空 chunk 并报警告。构建产物按 hash 命名，配合 Nginx 的一年缓存策略。

### 7.2 Nginx 三个关键配置

第一，try_files $uri $uri/ /index.html 兜底。不配这一条，/registrations 这类 history 路由刷新就 404，验收时一定会点到。第二，index.html 不缓存、assets 一年缓存，保证发版立即生效而静态资源又不必重复下载。第三，/api/ 反代不缓存响应（Cache-Control: no-store），否则取消报名后刷新还是旧状态。

### 7.3 容器化

前端镜像是 Node 到 Nginx 的两阶段构建：构建阶段用 node:22.22.2-alpine 执行 npm ci 与 npm run build，运行阶段只把 dist 拷进 nginx:alpine。最终镜像 75MB，构建阶段的 node_modules 不进运行镜像。

## 8 已知限制

@@CODE@@ 项                      现状                                    影响
@@CODE@@ 大页面                  4 个页面超过 300 行                       可读性尚可，但继续加功能会难维护
@@CODE@@ 单元测试                无测试与 lint 配置                        回归靠人工走查与接口测试集合
@@CODE@@ 注释代码                auth.js 与 feedback.js 各保留一段注释掉的示例路由   属模板占位，交付前应删除
@@CODE@@ dayjs                   已在依赖里但当前未使用                     建议移除或用于时间格式化
@@CODE@@ 主键类型                后端把 Long 序列化为字符串                 前端不能用 === 与数字比较，已有约定但容易被新代码破坏
@@CODE@@ 用户管理页              不做独立前端页面，走 Knife4j 演示           管理员启停用户需在文档页操作
@@CODE@@ 路由写法差异            registration.js 用了绝对路径，其他模块用相对路径   两种都能跑（Vue Router 允许子路由用绝对路径），但风格不统一，建议后续统一

## 9 三人分工

@@CODE@@ 成员   页面                    组件
@@CODE@@ zjx    Login、Home、LectureList、LectureDetail、LectureForm、NotFound、MainLayout    SearchBar、StatusTag
@@CODE@@ lhg    MyRegistration、RegistrationDetail、WaitlistManage                PaginationTable、FormDialog
@@CODE@@ lqk    Checkin、Stats、Profile                                           StatCard、EmptyState、FeedbackPanel

共享文件 request.js、router/index.js、MainLayout.vue 由 zjx 独占维护，其他人提 comment 不直接改。

## 附录 A 与评分表的对应关系

@@CODE@@ 评分项                      分值    本报告对应小节
@@CODE@@ C1 项目结构与组件化         10     第 2 章
@@CODE@@ C2 路由与守卫               8      第 3 章
@@CODE@@ C3 状态管理                 8      第 4 章
@@CODE@@ C4 Axios 与联调             8      第 5 章
@@CODE@@ C5 页面功能与交互           10     第 6 章
@@CODE@@ C6 构建与代码规范           6      第 7 章

其中 C1 要求的"无 300 行以上巨型页面"未完全达成，见 2.4 的如实说明；C6 的"无大段注释掉的代码"也未完全达成——auth.js 与 feedback.js 里各有一段注释掉的示例路由（属于建骨架时的模板占位），交付前删除即可，不影响构建与运行。项目没有 ESLint 配置，规范化靠人工约定与评审。

## 附录 B 截图说明

本报告的截图清单见 课程设计报告/截图清单.md 的 B 组，共 19 张，按角色分为三组：学生视角、主办方视角、管理员视角，另有登录态保持与失效跳转两组针对性截图。每条都标注了对应小节、建议文件名与判据，例如"三角色菜单差异"必须三张并排、菜单条数可见，而不是只截一张登录后的首页。
