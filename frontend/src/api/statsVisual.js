import request from './request'

/**
 * 图表数据接口（本次新增，配合 /stats/visual）。
 *
 * 只被管理端与教师端的统计页使用；学生调用会被后端 40004 拒绝。
 */

/** 报名状态分布（饼图）：[{ code, name, value }] */
export function getStatusDistribution() {
  return request.get('/stats/visual/status-distribution')
}

/** 各讲座报名与签到（条形图）：{ lectureIds, titles, registered, checkedIn, rates } */
export function getCheckinByLecture(limit = 8) {
  return request.get('/stats/visual/checkin-by-lecture', { params: { limit } })
}

/** 场地使用情况：[{ venueName, capacity, seatCount, lectureCount, registered, usageRate }] */
export function getVenueUsage() {
  return request.get('/stats/visual/venue-usage')
}

/** 签到时间分布（柱状图）：[{ hour, label, value }] */
export function getCheckinHourly() {
  return request.get('/stats/visual/checkin-hourly')
}
