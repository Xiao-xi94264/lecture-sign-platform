<template>
  <el-card shadow="never" class="stat-card">
    <div class="stat-title">{{ title }}</div>
    <div class="stat-value" :class="`color-${type}`">
      <span class="num" :class="{ 'num--text': !isNumber }">{{ displayValue }}</span>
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

/** 值是不是真的数字。不是（「加载中」「加载失败」）时不能套 28px 粗体，
    三个字用指标数字那么大，一屏四个卡片会像四行标题 */
const isNumber = computed(() => {
  const v = props.value
  if (v === null || v === undefined || v === '') return false
  return typeof v === 'number' || !Number.isNaN(Number(v))
})

/** 值不是数字时（如「加载中」「加载失败」）不显示单位，避免出现「加载中 场」 */
const showSuffix = computed(() => !!props.suffix && (typeof props.value === 'number' || !Number.isNaN(Number(props.value))))

const trendTagType = computed(() => (props.trend >= 0 ? 'success' : 'danger'))
</script>

<style scoped>
.stat-card {
  height: 100%;
}

/* 指标卡的信息层级：指标名（小、次色）→ 数值（大、墨色）→ 环比（小、带色）
   上一版三者挤在一起，26px 数字和 13px 标题只差 2 倍，扫视时不抓眼 */
.stat-title {
  margin-bottom: 10px;
  font-size: 12.5px;
  font-weight: 500;
  letter-spacing: 0.01em;
  color: var(--el-text-color-secondary);
}

.stat-value {
  display: flex;
  align-items: baseline;
  gap: 5px;
}

.stat-value .num {
  font-size: 28px;
  font-weight: 600;
  line-height: 1.15;
  letter-spacing: -0.01em;
}

.stat-value .suffix {
  font-size: 12.5px;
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

/* 加载中 / 加载失败：退回正文字号、统一次色。
   写在四个 color-* 之后，否则会被语义色覆盖成"绿色的加载中" */
.stat-value .num--text {
  font-size: 15px;
  font-weight: 500;
  letter-spacing: 0;
  color: var(--el-text-color-secondary);
}

.stat-trend {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: 10px;
}

.trend-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
