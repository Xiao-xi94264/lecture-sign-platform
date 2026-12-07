<template>
  <el-dialog
    :model-value="modelValue"
    :title="dialogTitle"
    :width="width"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    destroy-on-close
    @update:model-value="onVisibleChange"
    @closed="$emit('closed')"
  >
    <slot />

    <template #footer>
      <el-button :disabled="submitting" @click="onVisibleChange(false)">取 消</el-button>
      <!-- 提交按钮 loading + disabled 双保险：防止连点产生重复请求 -->
      <el-button type="primary" :loading="submitting" :disabled="submitting" @click="$emit('submit')">
        {{ confirmText }}
      </el-button>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed } from 'vue'

/**
 * FormDialog —— 新增/编辑复用弹窗（lhg 负责的复用组件）
 *
 * 复用方式：同一个弹窗，mode 为 'create' 时标题是"新增"，'edit' 时是"编辑"，
 * 表单内容由使用方通过默认插槽塞进来，提交动作只 emit 给父组件处理。
 * 关闭时不会自己清空表单 —— 由父组件在 @closed 里 reset，避免"关掉再打开还是上次的数据"。
 */
const props = defineProps({
  modelValue: { type: Boolean, default: false },
  /** create | edit */
  mode: { type: String, default: 'create' },
  /** 标题业务名词，例如"审核报名" */
  title: { type: String, default: '' },
  width: { type: String, default: '520px' },
  /** 提交中：按钮 loading 且禁止关闭，避免请求没回来就重复点 */
  submitting: { type: Boolean, default: false }
})

const emit = defineEmits(['update:modelValue', 'submit', 'closed'])

const dialogTitle = computed(() => {
  if (props.title) {
    return `${props.mode === 'edit' ? '编辑' : '新增'}${props.title}`
  }
  return props.mode === 'edit' ? '编辑' : '新增'
})

const confirmText = computed(() => (props.mode === 'edit' ? '保存' : '确定'))

const onVisibleChange = (visible) => {
  if (!visible && props.submitting) {
    return // 提交中不允许关闭，否则用户以为没提交成功会再点一次
  }
  emit('update:modelValue', visible)
}
</script>