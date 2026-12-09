import request from './request'

/**
 * 签到核销接口（owner: lqk）
 *
 * 路径规则：后端 context-path 已是 /api，这里写 /checkins/xxx，
 * 实际请求为 /api/checkins/xxx。request 拦截器已剥掉 Result 外壳，
 * return 的就是后端 Result.data。
 */

/** 学生自助签到，入参 { lectureId, checkinCode } */
export function checkinCreate(data) {
  return request.post('/checkins', data)
}

/** 主讲人/管理员批量核销，入参 { lectureId, registrationIds: Long[] } */
export function checkinBatch(data) {
  return request.post('/checkins/batch', data)
}

/** 签到记录分页，入参 { lectureId?, userId?, page, pageSize }，返回 PageVO */
export function checkinPage(params) {
  return request.get('/checkins', { params })
}

/** 标记报名记录已听讲（签到推进状态），路径参数为报名记录 ID */
export function markAttended(registrationId) {
  return request.patch(`/registrations/${registrationId}/attended`)
}
