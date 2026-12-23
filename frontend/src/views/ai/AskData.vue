<template>
  <div class="ai-ask">
    <el-card shadow="never" class="section">
      <template #header>
        <div class="head">
          <span class="card-title">智能问数</span>
          <span class="card-hint">
            用中文提问 → 生成 SQL → 安全校验 → 查库 → 出图表 · 当前引擎
            <b>{{ engine === 'LLM' ? '大模型' : '规则引擎' }}</b>
          </span>
        </div>
      </template>

      <div class="ask-bar">
        <el-input
          v-model="question"
          placeholder="例如：报名人数最多的 10 场讲座"
          clearable
          :disabled="loading"
          @keyup.enter="ask"
        >
          <template #prefix>
            <el-icon><ChatLineSquare /></el-icon>
          </template>
        </el-input>
        <el-button type="primary" :icon="Promotion" :loading="loading" @click="ask">提问</el-button>
      </div>

      <div class="samples">
        <span class="samples-label">可以这样问</span>
        <el-tag
          v-for="s in samples"
          :key="s"
          size="small"
          effect="plain"
          class="sample"
          @click="pick(s)"
        >
          {{ s }}
        </el-tag>
      </div>
    </el-card>

    <EmptyState v-if="!answer && !loading && !errorMsg" type="empty" description="还没有提问。点上面的示例问题，或自己输入一句中文。" />
    <EmptyState v-if="loading" type="loading" description="正在理解问题并查询数据库…" />
    <EmptyState v-if="errorMsg && !loading" type="error" :description="errorMsg" />

    <template v-if="answer && !loading">
      <!-- 结论先行：先给一句人话，再给数字，最后才是表和 SQL -->
      <el-card shadow="never" class="section conclusion">
        <div class="explain">{{ answer.explanation }}</div>
        <ul v-if="answer.insights?.length" class="insights">
          <li v-for="(t, i) in answer.insights" :key="i">{{ t }}</li>
        </ul>
      </el-card>

      <el-row :gutter="12" class="section">
        <el-col v-for="item in metrics" :key="item.label" :xs="12" :sm="6">
          <div class="sum-card">
            <div class="sum-value">{{ item.value }}</div>
            <div class="sum-label">{{ item.label }}</div>
          </div>
        </el-col>
      </el-row>

      <el-card v-if="showChart" shadow="never" class="section">
        <template #header>
          <div class="head">
            <span class="card-title">{{ answer.chartTitle }}</span>
            <span class="card-hint">{{ chartHint }}</span>
          </div>
        </template>
        <div ref="chartEl" class="chart"></div>
      </el-card>

      <el-card shadow="never" class="section">
        <template #header>
          <div class="head">
            <span class="card-title">查询结果</span>
            <span class="card-hint">共 {{ answer.rowCount }} 行 · {{ answer.elapsedMs }} ms</span>
          </div>
        </template>

        <el-table :data="answer.rows" size="default" stripe max-height="420">
          <el-table-column
            v-for="c in answer.columns"
            :key="c"
            :prop="c"
            :label="c"
            :min-width="c === answer.chartX ? 240 : 130"
            show-overflow-tooltip
          />
        </el-table>
      </el-card>

      <el-card shadow="never" class="section">
        <el-collapse v-model="openPanels">
          <el-collapse-item name="sql">
            <template #title>
              <span class="collapse-title">生成的 SQL 与安全校验（点开可核对）</span>
            </template>

            <div class="sql-block">
              <pre class="sql">{{ answer.sql }}</pre>
            </div>

            <div class="intent-line">
              <span class="label">意图识别</span>
              <span>{{ answer.intent }}</span>
              <el-tag
                v-for="k in answer.matchedKeywords"
                :key="k"
                size="small"
                type="info"
                effect="plain"
                class="kw"
              >
                {{ k }}
              </el-tag>
            </div>

            <el-timeline class="guard">
              <el-timeline-item
                v-for="(note, i) in answer.guardNotes"
                :key="i"
                :type="note.startsWith('拒绝') ? 'danger' : note.startsWith('修正') ? 'warning' : 'success'"
                size="normal"
              >
                {{ note }}
              </el-timeline-item>
            </el-timeline>

            <div class="meta">
              引擎 {{ answer.engine }} · 模板 {{ answer.templateId }} · 生成于 {{ answer.generatedAt }}
            </div>
          </el-collapse-item>
        </el-collapse>
      </el-card>
    </template>
  </div>
</template>

<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import * as echarts from 'echarts'
import { ElMessage } from 'element-plus'
import { ChatLineSquare, Promotion } from '@element-plus/icons-vue'
import EmptyState from '@/components/EmptyState.vue'
import { askData, getAiCapabilities } from '@/api/ai'

/**
 * 智能问数页面。<b>本文件由 lhg 独占维护。</b>
 *
 * 设计上有意"多说话"：普通报表页只给结果，这里把意图、生成 SQL、守卫逐条结论、
 * 耗时全摆出来。因为这个功能的说服力不在于"答得对"，而在于"答得可核对"——
 * 老师随手点开一条 SQL 就能自己粘到客户端跑一遍，数对不上就是系统的问题。
 */
const question = ref('')
const loading = ref(false)
const answer = ref(null)
const errorMsg = ref('')
const engine = ref('RULE')
const samples = ref(['全站数据总览', '报名状态分布', '报名人数最多的 10 场讲座'])
const openPanels = ref([])
const chartEl = ref(null)
let chart = null

onMounted(async () => {
  try {
    const cap = await getAiCapabilities()
    if (cap?.samples?.length) samples.value = cap.samples
    engine.value = cap?.engine || 'RULE'
  } catch {
    // 示例问题拿不到就用本地默认值，不影响提问
  }
})

onBeforeUnmount(() => {
  if (chart) {
    chart.dispose()
    chart = null
  }
})

const showChart = computed(() => {
  const a = answer.value
  return !!a && a.chartType !== 'table' && !!a.chartX && !!a.chartY && (a.rows?.length || 0) > 1
})

const chartHint = computed(() => {
  const a = answer.value
  if (!a) return ''
  const type = { bar: '柱状图', line: '折线图', pie: '饼图' }[a.chartType] || ''
  return `${type} · X 轴「${a.chartX}」· Y 轴「${a.chartY}」`
})

const metrics = computed(() => {
  const a = answer.value
  if (!a) return []
  return [
    { label: '识别到的模板', value: a.templateId },
    { label: '生成引擎', value: a.engine },
    { label: '结果行数', value: a.rowCount },
    { label: '总耗时', value: `${a.elapsedMs} ms` }
  ]
})

function pick(s) {
  question.value = s
  ask()
}

async function ask() {
  const q = question.value.trim()
  if (!q) {
    ElMessage.warning('先输入一个问题')
    return
  }
  loading.value = true
  errorMsg.value = ''
  if (chart) {
    chart.dispose()
    chart = null
  }
  try {
    answer.value = await askData(q)
    openPanels.value = ['sql']
  } catch (e) {
    answer.value = null
    // 拦截器已经弹过 ElMessage，这里只把信息留在页面上，便于回头对照
    errorMsg.value = e?.message || '这个问题没答上来，换个问法试试'
  } finally {
    loading.value = false
  }
  // 必须在 loading 置回 false、DOM 真的渲染出 .chart 之后再初始化 echarts：
  // 结果区包在 v-if="answer && !loading" 里，早一步 init 会拿到 null 容器直接返回，
  // 表现就是"卡片在、图是空白"（这个坑实测踩过一次）。
  if (answer.value) {
    await nextTick()
    renderChart()
  }
}

/** 图表标签压缩：日期只留 MM-DD，长标题截断，完整值在表格里看 */
function shortLabel(v) {
  if (v == null) return '-'
  let s = String(v)
  if (/^\d{4}-\d{2}-\d{2}/.test(s)) {
    s = s.slice(5, 10)
  }
  return s.length > 16 ? `${s.slice(0, 16)}…` : s
}

function renderChart() {
  const a = answer.value
  if (!showChart.value || !chartEl.value) return

  const xs = a.rows.map((r) => shortLabel(r[a.chartX]))
  const ys = a.rows.map((r) => Number(r[a.chartY]) || 0)

  let option
  if (a.chartType === 'pie') {
    option = {
      tooltip: { trigger: 'item' },
      legend: { bottom: 0, type: 'scroll' },
      series: [
        {
          type: 'pie',
          radius: ['40%', '66%'],
          center: ['50%', '46%'],
          data: xs.map((name, i) => ({ name, value: ys[i] })),
          label: { formatter: '{b} {d}%' }
        }
      ]
    }
  } else {
    option = {
      grid: { left: 56, right: 24, top: 28, bottom: xs.length > 6 ? 92 : 56 },
      tooltip: { trigger: 'axis' },
      xAxis: {
        type: 'category',
        data: xs,
        axisLabel: { rotate: xs.length > 6 ? 38 : 0, interval: 0, fontSize: 11 }
      },
      yAxis: { type: 'value', splitLine: { lineStyle: { type: 'dashed' } } },
      series: [
        {
          type: a.chartType === 'line' ? 'line' : 'bar',
          data: ys,
          smooth: a.chartType === 'line',
          barMaxWidth: 30,
          itemStyle: { borderRadius: a.chartType === 'bar' ? [4, 4, 0, 0] : 0 },
          areaStyle: a.chartType === 'line' ? { opacity: 0.12 } : undefined
        }
      ]
    }
  }

  if (!chart) chart = echarts.init(chartEl.value)
  chart.setOption(option, true)
  chart.resize()
}
</script>

<style scoped>
.section {
  margin-bottom: 16px;
}

.head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.card-title {
  font-size: 14px;
  font-weight: 600;
}

.card-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.ask-bar {
  display: flex;
  gap: 10px;
}

.samples {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 12px;
}

.samples-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.sample {
  cursor: pointer;
}

.conclusion {
  border-left: 3px solid var(--el-color-primary);
}

.explain {
  font-size: 14px;
  line-height: 1.7;
}

.insights {
  margin: 8px 0 0;
  padding-left: 18px;
  color: var(--el-text-color-regular);
  font-size: 13px;
  line-height: 1.8;
}

.sum-card {
  background: var(--el-fill-color-lighter);
  border-radius: 10px;
  padding: 14px 16px;
  text-align: center;
}

.sum-value {
  font-size: 18px;
  font-weight: 600;
  color: var(--el-color-primary);
}

.sum-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.chart {
  height: 340px;
  width: 100%;
}

.collapse-title {
  font-size: 13px;
  font-weight: 600;
}

.sql-block {
  background: var(--el-fill-color-light);
  border-radius: 8px;
  padding: 12px 14px;
  overflow-x: auto;
}

.sql {
  margin: 0;
  font-family: Consolas, 'Courier New', monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  word-break: break-all;
}

.intent-line {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin: 12px 0;
  font-size: 13px;
}

.intent-line .label {
  color: var(--el-text-color-secondary);
}

.kw {
  font-size: 11px;
}

.guard {
  margin-top: 8px;
  padding-left: 2px;
}

.meta {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}
</style>
