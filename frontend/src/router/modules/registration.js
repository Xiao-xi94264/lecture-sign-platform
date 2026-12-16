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
    // 候补队列是「跨讲座」的全局视图（要挑讲座才能看），主办方只需要看自己那几场的到场率，
    // 候补转正在签到核销里也能做，所以这里只留给管理员。
    meta: { title: '候补与名额', group: '报名', icon: 'Sort', roles: [3] }
  }
]