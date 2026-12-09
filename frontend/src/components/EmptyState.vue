<template>
  <div class="empty-state" :class="`is-${type}`">
    <el-icon v-if="type === 'loading'" class="state-icon is-loading"><Loading /></el-icon>
    <el-icon v-else-if="type === 'error'" class="state-icon"><Warning /></el-icon>
    <el-icon v-else class="state-icon"><Document /></el-icon>

    <p class="state-desc">{{ description || defaultDesc }}</p>

    <div v-if="type === 'error'" class="state-extra">
      <slot />
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'

/**
 * 三态占位组件（owner: lqk）。
 *
 * 列表/图表统一覆盖「加载中 / 空数据 / 错误」三种状态，避免页面在
 * 数据未到时留白。错误态可通过默认插槽放入「重试」按钮。
 *
 * @prop {'empty'|'loading'|'error'} type 状态
 * @prop {string} description 自定义文案，不传用默认文案
 */
const props = defineProps({
  type: {
    type: String,
    default: 'empty',
    validator: (v) => ['empty', 'loading', 'error'].includes(v)
  },
  description: {
    type: String,
    default: ''
  }
})

const defaultDesc = computed(() => {
  if (props.type === 'loading') return '加载中…'
  if (props.type === 'error') return '加载失败，请稍后重试'
  return '暂无数据'
})
</script>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 10px;
  padding: 32px 16px;
  color: var(--el-text-color-secondary);
}

.state-icon {
  font-size: 32px;
  color: var(--el-text-color-placeholder);
}

.is-loading .state-icon {
  animation: spin 1.2s linear infinite;
}

.state-desc {
  margin: 0;
  font-size: 13px;
}

.state-extra {
  margin-top: 4px;
}

@keyframes spin {
  to {
    transform: rotate(360deg);
  }
}
</style>
