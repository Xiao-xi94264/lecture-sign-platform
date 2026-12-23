/**
 * 智能问数路由（owner: lhg）。
 *
 * 只给主办方和管理员：这个页面能问出全站任意维度的聚合数据，
 * 学生端没有任何业务理由看全校报名漏斗。
 */
export default [
  {
    path: 'ai/ask',
    name: 'AiAsk',
    component: () => import('@/views/ai/AskData.vue'),
    meta: { title: '智能问数', group: '数据', icon: 'MagicStick', roles: [2, 3] }
  }
]
