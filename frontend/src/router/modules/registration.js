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
    meta: { title: '我的报名', icon: 'Tickets', roles: ['STUDENT', 'TEACHER', 'ADMIN'] }
  },
  {
    path: '/registrations/:id',
    name: 'RegistrationDetail',
    component: () => import('@/views/registration/RegistrationDetail.vue'),
    meta: { title: '报名详情', hidden: true, roles: ['STUDENT', 'TEACHER', 'ADMIN'] }
  },
  {
    path: '/waitlist',
    name: 'WaitlistManage',
    component: () => import('@/views/registration/WaitlistManage.vue'),
    meta: { title: '候补与名额', icon: 'Sort', roles: ['TEACHER', 'ADMIN'] }
  }
]