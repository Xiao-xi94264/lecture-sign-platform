/**
 * 讲座发布与管理相关路由（owner: zjx）
 *
 * 加页面就在下面数组里追加一项，不要改 router/index.js。
 *
 * 路径采用与后端接口一致的复数形式 `/lectures`、`/lectures/:id`：
 * 一方面与 `/registrations`、`/waitlist` 风格统一，另一方面 lqk 的「我的报名」页里
 * 已经有 `router.push('/lectures/' + lectureId)` 的跳转，沿用同一路径才不会留下死链。
 */
export default [
  {
    path: 'lectures',
    name: 'LectureList',
    component: () => import('@/views/lecture/LectureList.vue'),
    // 三种角色都能进，但看到的动作不同（学生只能报名，主办方/管理员可管理），
    // 具体分流在 LectureList.vue 内按 roleCode 决定。
    // 主办方只能看到自己发的讲座，菜单名跟着改成「我的讲座」，避免他以为是全校讲座清单。
    meta: {
      title: '讲座列表',
      titleByRole: { 2: '我的讲座' },
      group: '讲座',
      roles: [1, 2, 3],
      icon: 'Calendar'
    }
  },
  {
    path: 'lectures/:id',
    name: 'LectureDetail',
    component: () => import('@/views/lecture/LectureDetail.vue'),
    // hidden 只表示不在侧边栏菜单里出现，路由本身可正常访问
    meta: { title: '讲座详情', group: '讲座', hidden: true, roles: [1, 2, 3] }
  }
]
