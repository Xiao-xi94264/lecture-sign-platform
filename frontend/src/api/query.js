import request from '@/api/request'

/**
 * 按"人"检索接口。
 *
 * 与 `/api/registration` 那套"按讲座查人"相反：这里输入学号或工号，
 * 输出这个人参加/举办过的讲座清单，是一个联表只读查询。
 */
export function queryStudentLectures(params) {
  return request.get('/query/student-lectures', { params })
}

export function queryOrganizerLectures(params) {
  return request.get('/query/organizer-lectures', { params })
}

/** 候选提示：输姓名/学号/工号的一部分就能拿到人 */
export function queryUserHints(keyword) {
  return request.get('/query/users', { params: { keyword, limit: 8 } })
}
