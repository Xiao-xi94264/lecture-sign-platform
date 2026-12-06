/**
 * 签到核销相关路由（owner: lqk）
 *
 * 加页面就在下面数组里追加一项，不要改 router/index.js。
 * 格式说明见 router/index.js 顶部注释。
 */
export default [
  {
    path: 'checkin',
    name: 'Checkin',
    component: () => import('@/views/checkin/Checkin.vue'),
    meta: { title: '签到核销', group: '签到', roles: [1, 2, 3] }
  }
]
