/**
 * 讲座发布与管理相关路由（owner: zjx）
 *
 * 加页面就在下面数组里追加一项，不要改 router/index.js。
 */
export default [
  {
    path: 'lecture/list',
    name: 'LectureList',
    component: () => import('@/views/lecture/LectureList.vue'),
    // 三种角色都能进，但看到的动作不同（学生只能报名，主办方/管理员可管理），
    // 具体分流在 LectureList.vue 内按 roleCode 决定
    meta: { title: '讲座列表', group: '讲座', roles: [1, 2, 3], icon: 'Calendar' }
  },
  // {
  //   path: 'lecture/detail/:id',
  //   name: 'LectureDetail',
  //   component: () => import('@/views/lecture/LectureDetail.vue'),
  //   meta: { title: '讲座详情', hidden: true, roles: [1, 2, 3] }
  // }
]
