/**
 * 评价相关路由（owner: lqk）
 *
 * 加页面就在下面数组里追加一项，不要改 router/index.js。
 */
export default [
  {
    path: 'feedbacks',
    name: 'FeedbackMine',
    component: () => import('@/views/feedback/FeedbackMine.vue'),
    // 三端都要有评价入口，区别只在数据口径（后端按角色切）：
    // 学生=我提交过的，主办方=我名下讲座收到的，管理员=全站
    meta: {
      title: '我的评价',
      titleByRole: { 3: '评价管理' },
      group: '评价',
      roles: [1, 2, 3],
      icon: 'ChatDotRound'
    }
  }
  // {
  //   path: 'feedback/submit/:registrationId',
  //   name: 'FeedbackSubmit',
  //   component: () => import('@/views/feedback/FeedbackSubmit.vue'),
  //   meta: { title: '填写评价', hidden: true, roles: [1] }
  // }
]