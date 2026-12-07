<template>
  <el-form class="search-bar" :inline="true" @submit.prevent>
    <el-form-item
      v-for="field in visibleFields"
      :key="field.key"
      :label="field.label"
      class="search-item"
    >
      <!-- 文本输入：回车即查询，不必去点按钮 -->
      <el-input
        v-if="!field.type || field.type === 'input'"
        v-model="form[field.key]"
        :placeholder="field.placeholder || `请输入${field.label}`"
        :style="fieldStyle(field)"
        clearable
        @keyup.enter="onSearch"
      />

      <!-- 下拉：options 由页面给，组件不认识「草稿/已发布」这些业务值 -->
      <el-select
        v-else-if="field.type === 'select'"
        v-model="form[field.key]"
        :placeholder="field.placeholder || `请选择${field.label}`"
        :style="fieldStyle(field)"
        clearable
      >
        <el-option
          v-for="opt in field.options || []"
          :key="opt.value"
          :label="opt.label"
          :value="opt.value"
        />
      </el-select>

      <!-- 日期 / 日期时间区间：一个控件承载两个查询参数，见 rangeKeys 说明 -->
      <el-date-picker
        v-else-if="isRange(field)"
        v-model="form[field.key]"
        :type="field.type"
        :value-format="field.type === 'datetimerange' ? 'YYYY-MM-DD HH:mm:ss' : 'YYYY-MM-DD'"
        :start-placeholder="field.startPlaceholder || '开始'"
        :end-placeholder="field.endPlaceholder || '结束'"
        :style="fieldStyle(field, '340px')"
        unlink-panels
        range-separator="至"
      />
    </el-form-item>

    <el-form-item class="search-actions">
      <el-button type="primary" :loading="loading" @click="onSearch">
        <el-icon><Search /></el-icon>
        <span>查询</span>
      </el-button>
      <el-button :disabled="loading" @click="onReset">
        <el-icon><Refresh /></el-icon>
        <span>重置</span>
      </el-button>
      <!-- 右侧操作（如「新建讲座」）放这里，视觉上与查询按钮同一行 -->
      <slot name="extra" />
    </el-form-item>
  </el-form>
</template>

<script setup>
import { computed, reactive } from 'vue'

/**
 * SearchBar —— 查询条件栏（owner: zjx）
 *
 * 设计要点：
 *  1. **字段配置驱动**。页面只声明「有哪些条件、什么控件、什么选项」，
 *     不写重复的 form-item 模板；加一个筛选项只改一行配置。
 *  2. **区间控件拆成两个查询参数**。后端 LectureQuery 收的是 startFrom / startTo
 *     两个独立字段（都是 yyyy-MM-dd），而 el-date-picker 吐的是一个数组。
 *     若让每个页面自己拆，拆错顺序（把 to 传给 from）不会有任何报错，只会查不到数据。
 *     所以由组件通过 field.rangeKeys 统一拆，只在一处保证顺序。
 *  3. **空值不入参**。'' / null / 空数组一律剔除，不发 `?status=&startFrom=`。
 *     后端 status 是 Integer，空串能绑成 null 但 URL 会很脏；更麻烦的是分页参数
 *     被空值覆盖时会退化成默认值，排查时看不出原因。
 *  4. **渲染缺失的控件不报错**。type 写错时该字段直接不渲染，而不是抛异常，
 *     避免一个人在路由里写错类型导致整页白屏。
 *
 * 用法（以讲座列表为例）：
 * <pre>
 * const fields = [
 *   { key: 'keyword', label: '关键字', placeholder: '标题 / 主讲人 / 地点' },
 *   { key: 'status', label: '状态', type: 'select', width: '140px',
 *     options: Object.values(LECTURE_STATUS).map(s => ({ label: s.label, value: s.code })) },
 *   { key: 'startRange', label: '开始时间', type: 'daterange',
 *     rangeKeys: ['startFrom', 'startTo'] }
 * ]
 * </pre>
 * <pre>
 * <SearchBar :fields="fields" :loading="loading" @search="onSearch" @reset="onReset" />
 * </pre>
 */

const props = defineProps({
  /**
   * 字段配置数组。每项：
   * { key, label, type, placeholder, options, rangeKeys, width, defaultValue }
   *  - key          必填，唯一标识，也是 form 里的属性名
   *  - type         input（默认）| select | daterange | datetimerange
   *  - options      仅 select 用：[{ label, value }]，value 建议用数字，与后端 code 对齐
   *  - rangeKeys    仅区间控件用，如 ['startFrom','startTo']，顺序即 [起, 止]
   *  - width        控件宽度，默认区间 340px、其余 200px
   *  - defaultValue 重置时回到的值
   */
  fields: { type: Array, required: true },
  /** 查询按钮 loading，由页面在请求期间置 true */
  loading: { type: Boolean, default: false },
  /** 初始值（可选），key 与 fields[].key 对应；未给的字段取 defaultValue 或空 */
  defaults: { type: Object, default: () => ({}) }
})

const emit = defineEmits(['search', 'reset'])

const SUPPORTED_TYPES = ['input', 'select', 'daterange', 'datetimerange']

const isRange = (field) => field.type === 'daterange' || field.type === 'datetimerange'

/**
 * 只渲染认识得出来的控件类型。type 拼错时该字段整项跳过（连 label 一起），
 * 而不是留一个只有标签、没有控件的空单元格 —— 那种"看起来像坏了的表单"
 * 排查成本远高于直接不显示。
 */
const visibleFields = computed(() =>
  props.fields.filter((field) => !field.type || SUPPORTED_TYPES.includes(field.type))
)

const fieldStyle = (field, fallback = '200px') => ({ width: field.width || fallback })

/** 组件内部持有查询条件，父组件不需要 v-model，减少一层双向绑定 */
const form = reactive({})

const blankValue = (field) => {
  if (isRange(field)) return null // 区间未选时必须是 null，[] 会让日期控件显示两个空框
  if (props.defaults[field.key] !== undefined) return props.defaults[field.key]
  if (field.defaultValue !== undefined) return field.defaultValue
  return ''
}

function initForm() {
  Object.keys(form).forEach((key) => delete form[key])
  props.fields.forEach((field) => {
    form[field.key] = blankValue(field)
  })
}

initForm()

/**
 * 把内部状态整理成后端能直接用的扁平分页查询参数。
 *
 * 区间字段会拆成 rangeKeys 声明的两个 key，顺序固定为 [起, 止] —— 这是本组件
 * 唯一容易出错的地方，所以只在这里实现一次。
 */
function buildPayload() {
  const payload = {}
  props.fields.forEach((field) => {
    const value = form[field.key]

    if (isRange(field)) {
      const keys = field.rangeKeys
      if (!keys || keys.length < 2) return // 没声明拆法就不发，避免把数组塞进查询串
      const [from, to] = Array.isArray(value) ? value : []
      if (from) payload[keys[0]] = from
      if (to) payload[keys[1]] = to
      return
    }

    if (value === null || value === undefined) return
    const trimmed = typeof value === 'string' ? value.trim() : value
    if (trimmed === '') return
    payload[field.key] = trimmed
  })
  return payload
}

function onSearch() {
  emit('search', buildPayload())
}

/**
 * 重置：条件回到初始值，并把"已清空"的结果 emit 出去。
 *
 * 这里**不**再额外 emit search，否则父组件同时监听 search 与 reset 时会连发两次请求。
 * 父组件约定：在 reset 里把页码归 1 并重新加载。
 */
function onReset() {
  initForm()
  emit('reset', buildPayload())
}

/** 父组件需要在别处复用当前条件时（如导出、跳转后返回）读这个，避免再算一遍 */
defineExpose({ getPayload: buildPayload, reset: onReset })
</script>

<style scoped>
.search-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  /* 条件多时自动换行，行间留距，避免挤成一条 */
  row-gap: 4px;
}

.search-bar :deep(.el-form-item) {
  margin-right: 16px;
  margin-bottom: 12px;
}

/* 标签不换行，否则「开始时间」会被压成两行导致控件错位 */
.search-bar :deep(.el-form-item__label) {
  white-space: nowrap;
}

.search-actions {
  /* 操作区靠右，条件少时也不会贴着左边一坨 */
  margin-left: auto;
}

.search-actions :deep(.el-form-item__content) {
  gap: 8px;
}
</style>
