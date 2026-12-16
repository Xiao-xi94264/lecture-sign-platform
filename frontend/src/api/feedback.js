import request from './request'

/**
 * 讲座评价接口（owner: lqk）
 *
 * 后端 context-path 已是 /api，这里写 /feedbacks/xxx。
 */

/** 提交评价，入参 { registrationId, score, content?, anonymous } */
export function feedbackCreate(data) {
  return request.post('/feedbacks', data)
}

/** 讲座评价分页，入参 { lectureId?, page, pageSize }，返回 PageVO */
export function feedbackPage(params) {
  return request.get('/feedbacks', { params })
}

/** 我名下讲座的评价分页（主办方视角，管理员为全站），入参 { lectureId?, page, pageSize } */
export function feedbackMine(params) {
  return request.get('/feedbacks/mine', { params })
}
