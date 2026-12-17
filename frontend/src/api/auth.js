import request from './request'

/**
 * 账号与权限接口（owner: zjx）
 *
 * 路径规则：后端 context-path 已是 /api，所以这里写 /auth/xxx，
 * 实际请求是 /api/auth/xxx。不要重复写 /api/api/xxx。
 *
 * 返回值说明：request 拦截器已剥掉 Result 外壳，这里 return 的就是后端 Result.data。
 */

/** 登录，入参 { username, password }，返回 { token, userInfo } */
export function login(data) {
  return request.post('/auth/login', data)
}

/** 退出登录 */
export function logout() {
  return request.post('/auth/logout')
}

/** 获取当前登录用户信息（刷新页面后用它校验 token 是否仍有效） */
export function getCurrentUser() {
  return request.get('/auth/me')
}

/** 修改密码，入参 { oldPassword, newPassword } */
export function changePassword(data) {
  return request.put('/auth/password', data)
}

/**
 * 学生自助注册：学号即登录名。
 * 入参 { studentNo, password, realName, college?, className?, phone?, email? }
 */
export function register(data) {
  return request.post('/auth/register', data)
}

/**
 * 忘记密码：提交重置申请（免登录）。
 * 入参 { studentNo, realName, contact?, reason? }
 */
export function applyPasswordReset(data) {
  return request.post('/auth/password-reset', data)
}

/** 查询自己最新一条重置申请状态（免登录），查不到返回 null */
export function getLatestPasswordReset(studentNo) {
  return request.get('/auth/password-reset/latest', { params: { studentNo } })
}

/* ---------------- 以下仅管理员可用 ---------------- */

/** 密码重置申请分页列表，入参 { page, pageSize, keyword?, status? } */
export function pagePasswordResets(params) {
  return request.get('/users/password-resets', { params })
}

/** 通过申请并把该学号重置为初始密码，返回初始密码明文 */
export function approvePasswordReset(id) {
  return request.post(`/users/password-resets/${id}/approve`)
}

/** 拒绝申请，body { remark } */
export function rejectPasswordReset(id, data) {
  return request.post(`/users/password-resets/${id}/reject`, data)
}
