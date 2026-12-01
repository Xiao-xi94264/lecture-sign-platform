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
