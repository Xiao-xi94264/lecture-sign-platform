/**
 * 统计与个人中心路由（owner: lqk）
 *
 * 加页面就在下面数组里追加一项，不要改 router/index.js。
 * 格式说明见 router/index.js 顶部注释。
 */
export default [
  {
    path: 'stats',
    name: 'Stats',
    component: () => import('@/views/stats/Stats.vue'),
    meta: { title: '数据统计', group: '统计', roles: [2, 3] }
  },
  {
    path: 'profile',
    name: 'Profile',
    component: () => import('@/views/profile/Profile.vue'),
    meta: { title: '个人中心', group: '账号', roles: [1, 2, 3], hidden: true }
  }
]
