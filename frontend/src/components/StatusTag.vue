<template>
  <el-tag
    :type="meta.type"
    :effect="effect"
    :size="size"
    :disable-transitions="true"
    class="status-tag"
  >
    {{ meta.label }}
  </el-tag>
</template>

<script setup>
import { computed } from 'vue'
import { lectureStatusOf } from '@/api/lecture'

/**
 * StatusTag —— 状态标签（owner: zjx）
 *
 * 解决的问题：状态在库里是 code，在页面要变成「已发布」加对应颜色。如果每个页面
 * 各写一份 if/else，后端加一个状态就要改三处，且必然漏改一处。
 *
 * 两套字典，用 kind 切换：
 *  - kind="lecture"（默认）：讲座状态，值是 **数字 code**（0~5），字典来自
 *    {@link '@/api/lecture'} 的 LECTURE_STATUS —— 那里是接口契约（PATCH 请求体传的就是它），
 *    颜色也一并放在那儿，避免同一个状态在两个文件里各定义一次。
 *  - kind="registration"：报名状态，值是 **枚举名字符串**（'REGISTERED' 等）。
 *    数据库 registration.status 存的就是枚举名（2026-12-07 定稿），不是数字，
 *    所以这里不能按数字查表。
 *
 * 为什么两套字典风格不同不是笔误：Role / LectureStatus 用数字码是因为前端
 * meta.roles 按 [1,2,3] 比较；RegistrationStatus 用字符串是为了让 status_log
 * 直接 select 出来就是「候补 → 已报名」，答辩现场不用翻译。
 *
 * 容错：状态为 null / 空串 / 字典里查不到时，渲染灰色「—」或「未知状态」，
 * 绝不返回 undefined —— 模板里读 undefined.label 会让整个列表白屏。
 */

const props = defineProps({
  /** 状态值：kind=lecture 传数字 code，kind=registration 传枚举名 */
  status: { type: [Number, String], default: null },
  /** 字典选择：lecture | registration */
  kind: { type: String, default: 'lecture' },
  /** el-tag 尺寸 */
  size: { type: String, default: 'small' },
  /** 标签风格：light | plain | dark */
  effect: { type: String, default: 'light' }
})

/**
 * 报名状态字典。8 个状态与后端 RegistrationStatus 一一对应。
 *
 * 颜色语义（不要用涨红跌绿那套，那是行情场景的约定）：
 *  - 过程态：候补黄、已报名蓝
 *  - 达成态：已签到 / 已听讲 / 已评价都算完成了某个正向里程碑，用绿
 *  - 终态：已归档 / 已取消用灰
 *  - 异常：未到场用红，是唯一需要被看见的负向结果
 */
const REGISTRATION_STATUS = {
  WAITLISTED: { label: '候补', type: 'warning' },
  REGISTERED: { label: '已报名', type: 'primary' },
  CHECKED_IN: { label: '已签到', type: 'success' },
  ATTENDED: { label: '已听讲', type: 'success' },
  EVALUATED: { label: '已评价', type: 'success' },
  ARCHIVED: { label: '已归档', type: 'info' },
  CANCELLED: { label: '已取消', type: 'info' },
  NO_SHOW: { label: '未到场', type: 'danger' }
}

const isEmpty = (v) => v === null || v === undefined || v === ''

const meta = computed(() => {
  if (isEmpty(props.status)) {
    return { label: '—', type: 'info' }
  }

  if (props.kind === 'registration') {
    const key = String(props.status).trim().toUpperCase()
    return REGISTRATION_STATUS[key] || { label: `未知(${props.status})`, type: 'info' }
  }

  // 讲座状态：交给 api/lecture.js 的同一份字典，未知 code 它会返回「未知状态」
  return lectureStatusOf(props.status)
})
</script>

<style scoped>
.status-tag {
  /* 等宽数字，避免「已发布」与「已归档」在同一列里宽度跳动 */
  font-variant-numeric: tabular-nums;
}
</style>
