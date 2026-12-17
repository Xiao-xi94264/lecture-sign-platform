/**
 * 系统管理路由（本次新增）。
 *
 * 目前只有一项：密码重置审核。学生忘记密码只能在登录页提交申请，
 * 管理员在这里核对学号与姓名后重置为初始密码——这是唯一能改别人密码的入口，
 * 所以 roles 只给 3（管理员），主办方与学生都看不到这个菜单。
 */
export default [
  {
    path: 'admin/password-resets',
    name: 'PasswordResetAdmin',
    component: () => import('@/views/admin/PasswordReset.vue'),
    meta: { title: '密码重置审核', group: '系统管理', icon: 'Key', roles: [3] }
  }
]