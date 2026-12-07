/**
 * 讲座域的纯规则（owner: zjx）
 *
 * 列表页与详情页都要做同样两件事：判断"这个人能不能操作这条讲座"、
 * "这个状态还能变成哪些状态"。规则只写一份，否则两页迟早出现
 * "列表里能点、详情里不能点"这类自相矛盾的界面。
 *
 * 这里全部是**纯函数**，不 import store、不 import request，
 * 便于单测直接跑（传不同的 roleCode / lecture 就能覆盖全部分支）。
 */

/**
 * 可流转目标表 —— 后端 `LectureStateMachine` 的前端镜像。
 *
 * **只用于决定显示哪些按钮**，合法性最终由后端裁决（非法返回 11002）。
 * 前端镜像一份是为了避免"先点一下、请求失败、才知道不能这么操作"的体验；
 * 两者不一致时以后端为准，且以后端变更时必须同步本表。
 *
 * 与后端一致的两条约束：
 *  - 不允许回退（已发布不能回草稿，已结束不能回进行中）；
 *  - 已发布可直接「开始」（不必先点「截止」），但已开始不能退回「已截止」。
 */
export const TRANSITIONS = {
  0: [{ to: 1, label: '发布', type: 'primary' }],
  1: [
    { to: 2, label: '截止', type: 'warning' },
    { to: 3, label: '开始', type: 'success' }
  ],
  2: [{ to: 3, label: '开始', type: 'success' }],
  3: [{ to: 4, label: '结束', type: 'warning' }],
  4: [{ to: 5, label: '归档', type: 'info' }]
}

/**
 * 某状态的可流转目标。
 *
 * 这里必须显式拦掉 null / undefined / 空串，**不能只写 `Number(status)`**：
 * `Number(null)`、`Number('')`、`Number(undefined)` 在 JS 里算出来分别是
 * 0 / 0 / NaN，而 0 恰好是「草稿」的 code —— 一条状态为空的脏数据会因此
 * 被当成草稿，界面上冒出「发布」按钮，点下去后端报 11010 状态数据异常。
 *
 * 也不能省 `Number()`：status 从接口来是数字，但从路由 query 或本地缓存回来时
 * 可能是字符串 '1'，`TRANSITIONS['1']` 取不到值（对象键不做自动转型），
 * 结果就是"明明已发布却一个按钮都没有"。
 */
export const transitionsOf = (status) => {
  if (status === null || status === undefined || status === '') return []
  const code = Number(status)
  if (!Number.isInteger(code)) return []
  return TRANSITIONS[code] || []
}

/**
 * 能否操作某条讲座（编辑 / 流转 / 删除）。
 *
 * 三条判断缺一不可：管理员全放行；主办方**只能动自己创建的**；学生一律不放行。
 *
 * 为什么必须按行判定而不是只看角色：主办方在列表里能看到别人创建的已发布讲座，
 * 若只按 roleCode 显示按钮，就会出现"按钮看得见、点了后端报无权限"。
 *
 * organizerId 是 Long 序列化后的字符串，userId 也可能是数字或字符串，
 * 两侧统一 String() 再比，避免 `1234 === '1234'` 恒为 false 导致按钮永不出现。
 */
export function canOperate(roleCode, userId, lecture) {
  const code = Number(roleCode)
  if (code === 3) return true
  if (code !== 2) return false
  if (lecture?.organizerId === null || lecture?.organizerId === undefined) return false
  return String(lecture.organizerId) === String(userId)
}

/**
 * 状态流转前的确认文案。
 *
 * 发布是不可逆的分水岭（学生从此可见、签到码自动生成），单独给一段更明确的提示，
 * 其余流转统一用一句"不可撤销"。文案放在这里是为了列表页与详情页一字不差。
 */
export function transitionTip(lecture, item) {
  if (Number(lecture?.status) === 0) {
    return `「${lecture.title}」发布后将对学生可见，并自动生成签到码。发布后不能退回草稿，确定发布吗？`
  }
  return `确定将「${lecture?.title}」变更为「${item.label}」状态吗？该操作不可撤销。`
}
