<template>
  <div class="stats-page">
    <el-card shadow="never" class="section">
      <div class="filter-bar">
        <el-date-picker
          v-model="dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          @change="loadAll"
        />
        <el-button text :icon="Refresh" @click="loadAll">刷新</el-button>
      </div>

      <el-row :gutter="16">
        <el-col :span="8">
          <StatCard title="讲座总数" :value="overview.totalLectures" suffix="场" />
        </el-col>
        <el-col :span="8">
          <StatCard title="有效报名" :value="overview.totalRegistrations" suffix="人" />
        </el-col>
        <el-col :span="8">
          <StatCard title="签到人数" :value="overview.totalCheckins" suffix="人" />
        </el-col>
        <el-col :span="8">
          <StatCard title="评价总数" :value="overview.totalFeedbacks" suffix="条" />
        </el-col>
        <el-col :span="8">
          <StatCard title="平均到场率" :value="overview.attendanceRate" suffix="%" type="success" />
        </el-col>
        <el-col :span="8">
          <StatCard title="平均评分" :value="overview.avgScore" suffix="分" type="warning" />
        </el-col>
      </el-row>
    </el-card>

    <el-card shadow="never" class="section">
      <template #header><span class="card-title">各讲座到场率</span></template>
      <EmptyState v-if="rateLoading" type="loading" />
      <EmptyState v-else-if="rateError" type="error" description="到场率加载失败">
        <el-button size="small" @click="loadRate">重试</el-button>
      </EmptyState>
      <EmptyState v-else-if="!rateList.length" type="empty" description="暂无到场率数据" />
      <div v-else ref="chartRef" class="chart" />
    </el-card>
  </div>
</template>

<script setup>
import { nextTick, onMounted, onUnmounted, reactive, ref } from 'vue'
import * as echarts from 'echarts'
import { Refresh } from '@element-plus/icons-vue'
import StatCard from '@/components/StatCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import { getOverview, getAttendanceRate } from '@/api/stats'

/**
 * 统计页（owner: lqk）。总览卡片 + 各讲座到场率柱状图。
 * 后端聚合接口未就绪前卡片与图表为空，属预期。
 */
const overview = reactive({
  totalLectures: 0,
  totalRegistrations: 0,
  totalCheckins: 0,
  totalFeedbacks: 0,
  attendanceRate: 0,
  avgScore: 0
})

const rateList = ref([])
const rateLoading = ref(false)
const rateError = ref(false)
const dateRange = ref(null)

const chartRef = ref(null)
let chartInstance = null

async function loadOverview() {
  try {
    const data = await getOverview()
    if (data) Object.assign(overview, data)
  } catch {
    // 拦截器统一提示
  }
}

async function loadRate() {
  rateLoading.value = true
  rateError.value = false
  try {
    const params = {}
    if (dateRange.value?.length === 2) {
      params.startDate = dateRange.value[0]
      params.endDate = dateRange.value[1]
    }
    const data = await getAttendanceRate(params)
    rateList.value = data || []
    await nextTick()
    if (rateList.value.length) {
      renderChart()
    } else {
      clearChart()
    }
  } catch {
    rateError.value = true
    clearChart()
  } finally {
    rateLoading.value = false
  }
}

function clearChart() {
  if (chartInstance) {
    chartInstance.dispose()
    chartInstance = null
  }
}

function renderChart() {
  if (!chartRef.value) return
  if (!chartInstance) {
    chartInstance = echarts.init(chartRef.value)
  }
  chartInstance.setOption({
    tooltip: { trigger: 'axis', valueFormatter: (v) => `${v}%` },
    grid: { left: 40, right: 16, top: 24, bottom: 40 },
    xAxis: {
      type: 'category',
      data: rateList.value.map((item) => item.lectureTitle || `讲座 ${item.lectureId}`),
      axisLabel: { interval: 0, rotate: 20 }
    },
    yAxis: { type: 'value', max: 100, axisLabel: { formatter: '{value}%' } },
    series: [
      {
        type: 'bar',
        data: rateList.value.map((item) => Number(item.attendanceRate) || 0),
        barWidth: '40%',
        itemStyle: { borderRadius: [4, 4, 0, 0] }
      }
    ]
  })
}

function loadAll() {
  loadOverview()
  loadRate()
}

function onResize() {
  chartInstance?.resize()
}

onMounted(() => {
  loadAll()
  window.addEventListener('resize', onResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', onResize)
  chartInstance?.dispose()
  chartInstance = null
})
</script>

<style scoped>
.section {
  margin-bottom: 16px;
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 16px;
}

.card-title {
  font-size: 14px;
  font-weight: 500;
}

.chart {
  width: 100%;
  height: 320px;
}
</style>
