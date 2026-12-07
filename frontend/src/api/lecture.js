import request from './request'

/**
 * 讲座发布与管理接口封装（owner: zjx）
 *
 * 对应后端 `lecture/controller/LectureController`，六个接口覆盖讲座全生命周期：
 * 列表 → 详情 → 新建 → 修改 → 状态流转 → 删除。
 *
 * 三条约定，与 api/auth.js、api/registration.js 一致：
 *  1. 路径**不带** /api 前缀。后端 context-path 已是 /api，前端 baseURL 也是 /api，
 *     写成 '/api/lectures' 实际会打到 /api/api/lectures 而 404。
 *  2. 页面里禁止直接 import axios，一律走这里。
 *  3. request.js 的响应拦截器已剥掉 Result 外壳，这里 return 的直接是 Result.data，
 *     即 LectureVO / PageVO 本身，业务代码不要再写 res.data.data。
 *
 * 六个接口都需要登录（不在后端白名单里），未登录或 token 失效会被拦截器统一踢回登录页。
 */

/**
 * 讲座状态码，与后端 `common/enums/LectureStatus` 一一对应。
 *
 * 这组数字是**后端契约**：`PATCH /lectures/{id}/status` 的请求体传的是 code，
 * `LectureVO.status` 返回的也是 code。后端枚举一旦增删，这里必须同步，
 * 否则会出现"状态标签显示未知"或"点了按钮后端报 11002 非法流转"。
 *
 * label 用于页面展示，type 用于 el-tag 的颜色（Element Plus 的语义色，
 * 不要用涨红跌绿那套，那是行情场景的约定）。
 */
export const LECTURE_STATUS = {
  DRAFT: { code: 0, label: '草稿', type: 'info' },
  PUBLISHED: { code: 1, label: '已发布', type: 'success' },
  CLOSED: { code: 2, label: '已截止', type: 'warning' },
  ONGOING: { code: 3, label: '进行中', type: 'primary' },
  FINISHED: { code: 4, label: '已结束', type: 'info' },
  ARCHIVED: { code: 5, label: '已归档', type: 'info' }
}

/**
 * 按 code 取状态元信息，未知 code 返回兜底项而不是 undefined。
 *
 * 后端遇到脏数据时 `LectureVO.statusName` 会是「未知状态」，这里保持同样的
 * 保守姿态：宁可显示"未知状态"，也不要让页面因为读 undefined.label 而白屏。
 */
export function lectureStatusOf(code) {
  const found = Object.values(LECTURE_STATUS).find((item) => item.code === Number(code))
  return found || { code: Number(code), label: '未知状态', type: 'info' }
}

/**
 * 把 Date / 时间字符串统一转成后端要求的 `yyyy-MM-dd HH:mm:ss`。
 *
 * **这是表单最容易踩的一处**：后端 JacksonConfig 把 LocalDateTime 的
 * 反序列化格式固定为 `yyyy-MM-dd HH:mm:ss`，不是 ISO 的带 T 格式。
 * Element Plus 的 el-date-picker 默认 `value-format` 是 Date 对象，
 * 直接塞进请求体会被序列化成 `2026-12-20T10:00:00.000Z`，后端解析失败报 40001。
 *
 * 用法：给 el-date-picker 设 `value-format="YYYY-MM-DD HH:mm:ss"` 后
 * 拿到的本来就是字符串，可以跳过本函数；若忘了设，就用它兜一层。
 */
export function toDateTimeString(value) {
  if (!value) return null
  if (typeof value === 'string') {
    // 已是目标格式直接返回；带 T 的 ISO 串才需要处理
    if (/^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$/.test(value)) return value
    return value.replace('T', ' ').slice(0, 19)
  }
  const d = value instanceof Date ? value : new Date(value)
  if (Number.isNaN(d.getTime())) return null
  const pad = (n) => String(n).padStart(2, '0')
  return (
    `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ` +
    `${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`
  )
}

/**
 * 1. 讲座分页列表。
 *
 * 可见性由后端按角色过滤，前端不做二次过滤，也不要用前端过滤去"隐藏"草稿——
 * 那只是把数据藏起来，换个请求照样能拿到。
 *
 * @param {Object} params
 * @param {string} [params.keyword]     标题/主讲人/地点模糊匹配
 * @param {number} [params.status]      状态 code，0~5，见 LECTURE_STATUS
 * @param {string} [params.startFrom]   开始时间下界，格式 `yyyy-MM-dd`
 * @param {string} [params.startTo]     开始时间上界，格式 `yyyy-MM-dd`
 * @param {string} [params.organizerId] 按主办方过滤（长整型，注意是字符串）
 * @param {number} [params.page=1]      页码，从 1 开始
 * @param {number} [params.pageSize=10] 每页条数，上限 100
 * @returns {Promise<{records: Array, total: string, page: string, pageSize: string}>}
 *          total 也是字符串（后端把 Long 全序列化成字符串），做算术前先 Number()。
 */
export function getLectureList(params) {
  return request.get('/lectures', { params })
}

/** 2. 讲座详情。草稿对非本人返回 11001（按'不存在'处理，不暴露存在性）。 */
export function getLectureDetail(id) {
  return request.get(`/lectures/${id}`)
}

/**
 * 3. 新建讲座。仅主办方与管理员，学生调用返回 40004。
 *
 * 创建后固定是草稿状态，需要再调 changeLectureStatus(id, 1) 发布。
 * 成功返回 LectureVO，其中 id 是字符串。
 *
 * @param {Object} data
 * @param {string} data.title                必填，≤100 字
 * @param {string} data.speaker              必填，≤50 字
 * @param {string} [data.speakerTitle]       ≤50 字
 * @param {string} data.location             必填，≤100 字
 * @param {string} data.startTime            必填，`yyyy-MM-dd HH:mm:ss`
 * @param {string} data.endTime              必填，必须晚于 startTime
 * @param {number} [data.capacity=0]         0 表示不限名额
 * @param {string} [data.coverUrl]           ≤255 字
 * @param {string} [data.description]        ≤2000 字
 */
export function createLecture(data) {
  return request.post('/lectures', data)
}

/**
 * 4. 修改讲座信息。仅草稿与已发布可改，其余状态返回 11002。
 *
 * 字段为 null / 不传表示"不修改"，不是"清空"。想把简介清空要传空字符串 ''，
 * 传 null 后端会当作没提交这个字段。这一点与 PUT 的语义不同，容易误解，写在这里备注。
 *
 * @param {string} id 讲座 ID（字符串）
 * @param {Object} data 字段同 createLecture，全部可选
 */
export function updateLecture(id, data) {
  return request.put(`/lectures/${id}`, data)
}

/**
 * 5. 讲座状态流转。只开一个接口，不给"发布/截止/开始/结束/归档"各配一个。
 *
 * 合法流转（后端 LectureStateMachine 校验，非法返回 11002）：
 *   草稿(0) → 已发布(1)
 *   已发布(1) → 已截止(2) | 进行中(3)
 *   已截止(2) → 进行中(3)
 *   进行中(3) → 已结束(4)
 *   已结束(4) → 已归档(5)
 *
 * 两条容易踩的规则：
 *  - **不允许回退**，也不允许同状态重复提交（重复点"发布"会被告知非法流转）；
 *  - 发布时会校验开始时间是否已过，已过则返回 40001；并自动生成 8 位签到码。
 *
 * @param {string} id 讲座 ID
 * @param {number} status 目标状态 code，见 LECTURE_STATUS
 */
export function changeLectureStatus(id, status) {
  return request.patch(`/lectures/${id}/status`, { status })
}

/**
 * 6. 删除讲座。仅草稿可删（逻辑删除），已发布及之后请走归档。
 *
 * 前端不要因为"只有草稿能删"就只在前端隐藏按钮，后端仍会校验并返回 11002。
 */
export function deleteLecture(id) {
  return request.delete(`/lectures/${id}`)
}
