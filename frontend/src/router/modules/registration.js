/**
 * 报名域路由（lhg）。
 * 说明：router/index.js 用 import.meta.glob 汇总 modules/*.js，新增页面不用改共享文件；
 * 菜单由 MainLayout 按 meta.title 自动生成，meta.roles 控制哪些角色可见。
 */
export default [
  {
    path: '/registrations',
    name: 'MyRegistration',
    component: () => import('@/views/registration/MyRegistration.vue'),
    meta: { title: '我的报名', group: '报名', icon: 'Tickets', roles: [1] }
  },
  {
    path: '/registrations/:id',
    name: 'RegistrationDetail',
    component: () => import('@/views/registration/RegistrationDetail.vue'),
    meta: { title: '报名详情', group: '报名', hidden: true, roles: [1, 2, 3] }
  },
  {
    path: '/waitlist',
    name: 'WaitlistManage',
    component: () => import('@/views/registration/WaitlistManage.vue'),
    // 「报名与候补」：跨讲座的候补队列 + 报名总表（审核 / 未签到取消），只给管理员。
    // 主办方自己的名单/核销/听讲在「签到核销」页按讲座看（/checkin?lectureId=），
    // 那里一个页面就能完成，不需要看跨讲座的总表，也不该给他这个菜单。
    meta: { title: '报名与候补', group: '报名', icon: 'Sort', roles: [3] }
  }
]