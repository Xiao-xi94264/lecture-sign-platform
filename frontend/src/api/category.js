import request from './request'

/**
 * 讲座分类字典接口封装（owner: zjx）
 *
 * 对应后端 `lecture/controller/CategoryController`，四个接口：
 * 列表 → 新建 → 修改 → 删除。
 *
 * 三条与 api/lecture.js 完全一致的约定：
 *  1. 路径不带 /api（后端 context-path 已是 /api，前端 baseURL 也是 /api）；
 *  2. 页面里禁止直接 import axios；
 *  3. request.js 已剥掉 Result 外壳，这里 return 的直接是 data
 *     （列表接口是 CategoryVO[] 数组，不是分页对象）。
 *
 * 权限：列表登录即可访问（学生列表页要按分类筛选）；增删改仅管理员，
 * 其余角色调用返回 40004，前端不要靠隐藏按钮当权限。
 */

/**
 * 1. 分类列表。按 sortNo 升序，含各分类下的有效讲座数 lectureCount。
 *
 * 分类只有个位数行，接口**不分页**。前端拿到后存一份，
 * 讲座列表的筛选下拉和讲座表单的分类选择共用同一份数据，
 * 不要在两个组件里各请求一次。
 *
 * @returns {Promise<Array<{id: string, code: string, name: string, sortNo: number, lectureCount: string}>>}
 *          id / lectureCount 是字符串（后端把 Long 全序列化成字符串），
 *          只用于展示时不需转换；做算术前先 Number()
 */
export function getCategoryList() {
  return request.get('/categories')
}

/**
 * 2. 新建分类。仅管理员。
 *
 * code 创建后不可修改，所以这里要求调用方想清楚再提：
 * 只允许大写字母、数字、下划线，且以字母开头（后端同样校验，不通过的返回 40001）。
 *
 * @param {Object} data
 * @param {string} data.code  必填，唯一，大写字母/数字/下划线，≤32 字符
 * @param {string} data.name  必填，≤50 字
 * @param {number} [data.sortNo=0] 越小越靠前
 */
export function createCategory(data) {
  return request.post('/categories', data)
}

/**
 * 3. 修改分类。仅管理员。只能改 name / sortNo，code 不可改。
 *
 * @param {string} id 分类 ID（字符串）
 * @param {Object} data { name?, sortNo? }，字段为 null 表示不修改
 */
export function updateCategory(id, data) {
  return request.put(`/categories/${id}`, data)
}

/**
 * 4. 删除分类。仅管理员，逻辑删除。
 *
 * 分类下仍有讲座时后端返回 11006 拒绝，不会出现"删了分类把讲座也带走"。
 * 这是有意的：字典表的删除应该是显式的、需要先迁移数据。
 *
 * @param {string} id 分类 ID
 */
export function deleteCategory(id) {
  return request.delete(`/categories/${id}`)
}

/**
 * 「未分类」选项的虚拟 ID。
 *
 * 后端约定：`GET /lectures?categoryId=0` 表示"只看未分类"。
 * 数据库里 lecture.category_id 为 NULL 的行不存在分类 ID，
 * 所以用 0 这个不可能成为雪花 ID 的值做哨兵，
 * 前端下拉里与真实分类放在同一组选项中。
 */
export const UNCATEGORIZED_ID = 0
