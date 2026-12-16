import request from './request'

/**
 * 选座接口（本次新增）。
 *
 * 四个接口都返回最新的座位图（SeatMapVO），前端直接整体替换即可，
 * 不需要选完再单独拉一次列表——少一次往返，也不会出现"选了但界面没刷新"。
 */

/** 本场座位图 */
export function getSeatMap(lectureId) {
  return request.get(`/lectures/${lectureId}/seats`)
}

/** 自选座位 */
export function claimSeat(lectureId, seatNo) {
  return request.post(`/lectures/${lectureId}/seats`, { seatNo })
}

/** 随机分配 */
export function randomSeat(lectureId) {
  return request.post(`/lectures/${lectureId}/seats/random`)
}

/** 释放座位 */
export function releaseSeat(lectureId) {
  return request.delete(`/lectures/${lectureId}/seats`)
}
