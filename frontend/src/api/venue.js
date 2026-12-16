import request from './request'

/**
 * 场地与路线接口（本次新增）。
 *
 * 路径规则与全项目一致：后端 context-path 已是 /api，这里写 /venues/xxx。
 */

/** 场地列表，params: { keyword, type, minCapacity, maxCapacity } */
export function listVenues(params) {
  return request.get('/venues', { params })
}

/** 场地详情 */
export function getVenue(id) {
  return request.get(`/venues/${id}`)
}

/** 新增场地（主办方 / 管理员） */
export function createVenue(data) {
  return request.post('/venues', data)
}

/** 修改场地 */
export function updateVenue(id, data) {
  return request.put(`/venues/${id}`, data)
}

/** 启用 / 停用（仅管理员） */
export function changeVenueStatus(id, status) {
  return request.patch(`/venues/${id}/status`, null, { params: { status } })
}

/** 删除场地（仅管理员） */
export function deleteVenue(id) {
  return request.delete(`/venues/${id}`)
}

/** 场地座位图（管理端预览）；传 lectureId 可看到该场讲座的占座情况 */
export function getVenueSeats(id, lectureId) {
  return request.get(`/venues/${id}/seats`, { params: { lectureId } })
}

/** 某个座位的进出场路线（按座位行列实时计算，每个座位都不一样） */
export function getSeatRoute(lectureId, seatNo) {
  return request.get(`/venues/lectures/${lectureId}/seat-route`, { params: { seatNo } })
}

/** 场地路线，params: { type } */
export function getVenueRoutes(id, params) {
  return request.get(`/venues/${id}/routes`, { params })
}

/** 按讲座查场地与路线，返回 { venue, routes } */
export function getLectureRoutes(lectureId) {
  return request.get(`/venues/lectures/${lectureId}/routes`)
}

/** 给讲座安排场地 */
export function bindLectureVenue(lectureId, venueId) {
  return request.put(`/venues/lectures/${lectureId}`, null, { params: { venueId } })
}

/** 讲座当前场地，未安排时返回 null */
export function getLectureVenue(lectureId) {
  return request.get(`/venues/lectures/${lectureId}`)
}
