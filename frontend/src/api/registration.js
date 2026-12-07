import request from './request'

/**
 * 报名域接口封装（lhg）。
 * 约定：
 *  - 统一走 request.js，页面里禁止直接 import axios；
 *  - 路径不带 /api 前缀，baseURL 已配成 /api（开发走 Vite proxy，生产走 Nginx 反代）；
 *  - request.js 的响应拦截器已经解包 Result，这里直接拿到 data 本身。
 */

/** 报名（名额满自动转候补） */
export const registerLecture = (lectureId) =>
  request.post(`/lectures/${lectureId}/registrations`)

/** 取消报名（只能取消自己的） */
export const cancelRegistration = (id) => request.delete(`/registrations/${id}`)

/** 我的报名（分页） */
export const getMyRegistrations = (params) => request.get('/registrations/mine', { params })

/** 报名详情（含状态时间线与可执行动作） */
export const getRegistrationDetail = (id) => request.get(`/registrations/${id}`)

/** 某讲座的报名列表（管理员 / 主讲人） */
export const getLectureRegistrations = (lectureId, params) =>
  request.get(`/lectures/${lectureId}/registrations`, { params })

/** 审核报名 */
export const approveRegistration = (id, data) =>
  request.patch(`/registrations/${id}/approve`, data)

/** 候补转正 */
export const promoteRegistration = (id, data) =>
  request.patch(`/registrations/${id}/promote`, data)

/** 候补队列（按队号正序） */
export const getWaitlist = (params) => request.get('/registrations/waitlist', { params })

/** 未签到取消（异常分支，管理员 / 主讲人） */
export const markNoShow = (id, data) => request.patch(`/registrations/${id}/cancel`, data)