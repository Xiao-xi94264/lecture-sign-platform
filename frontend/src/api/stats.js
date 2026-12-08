import request from './request'

/**
 * 统计接口（owner: lqk）
 *
 * 只读聚合数据，不写业务表。后端 context-path 已是 /api，这里写 /stats/xxx。
 */

/** 总览卡片数据：讲座/报名/签到/评价数 + 总到场率 + 均分；入参 { startDate?, endDate? } */
export function getOverview(params) {
  return request.get('/stats/overview', { params })
}

/** 单场讲座统计：报名/签到/到场率/评价数/均分，路径参数为讲座 ID */
export function getLectureStats(lectureId) {
  return request.get(`/stats/lectures/${lectureId}`)
}

/** 到场率按讲座聚合，入参 { lectureId?, startDate?, endDate? } */
export function getAttendanceRate(params) {
  return request.get('/stats/attendance-rate', { params })
}
