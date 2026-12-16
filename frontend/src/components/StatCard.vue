<template>
  <el-card shadow="never" class="stat-card">
    <div class="stat-title">{{ title }}</div>
    <div class="stat-value" :class="`color-${type}`">
      <span class="num">{{ displayValue }}</span>
      <span v-if="showSuffix" class="suffix">{{ suffix }}</span>
    </div>
    <div v-if="trend !== null && trend !== undefined" class="stat-trend">
      <el-tag :type="trendTagType" size="small" effect="plain">
        <el-icon><component :is="trend >= 0 ? 'CaretTop' : 'CaretBottom'" /></el-icon>
        {{ Math.abs(trend) }}{{ trendUnit }}
      </el-tag>
      <span class="trend-label">{{ trendLabel }}</span>
    </div>
  </el-card>
</template>

<script setup>
import { computed } from 'vue'

/**
 * 统计卡片（owner: lqk）。用于统计页顶部指标卡：标题 + 数值 + 单位 + 可选环比。
 *
 * @prop {string} title 指标名
 * @prop {number|string} value 指标值
 * @prop {string} suffix 单位（% / 分 / 人 等）
 * @prop {'primary'|'success'|'warning'|'danger'} type 数值配色
 * @prop {number} trend 环比数值，正为升、负为降；不传则不展示环比
 * @prop {string} trendUnit 环比单位，默认 '%'
 * @prop {string} trendLabel 环比说明文案
 */
const props = defineProps({
  title: { type: String, required: true },
  value: { type: [Number, String], default: 0 },
  suffix: { type: String, default: '' },
  type: {
    type: String,
    default: 'primary',
    validator: (v) => ['primary', 'success', 'warning', 'danger'].includes(v)
  },
  trend: { type: Number, default: null },
  trendUnit: { type: String, default: '%' },
  trendLabel: { type: String, default: '较上期' }
})

const displayValue = computed(() => (props.value === null || props.value === undefined ? '-' : props.value))

/** 值不是数字时（如「加载中」「加载失败」）不显示单位，避免出现「加载中 场」 */
const showSuffix = computed(() => !!props.suffix && (typeof props.value === 'number' || !Number.isNaN(Number(props.value))))

const trendTagType = computed(() => (props.trend >= 0 ? 'success' : 'danger'))
</script>

<style scoped>
.stat-card {
  height: 100%;
}

.stat-title {
  font-size: 13px;
  color: var(--el-text-color-secondary);
  margin-bottom: 8px;
}

.stat-value {
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.stat-value .num {
  font-size: 26px;
  font-weight: 600;
  line-height: 1.2;
}

.stat-value .suffix {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.color-primary .num {
  color: var(--el-text-color-primary);
}

.color-success .num {
  color: var(--el-color-success);
}

.color-warning .num {
  color: var(--el-color-warning);
}

.color-danger .num {
  color: var(--el-color-danger);
}

.stat-trend {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 8px;
}

.trend-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
