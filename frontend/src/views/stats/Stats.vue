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

      <el-row :gutter="16" class="overview-row">
        <el-col :span="8">
          <StatCard :title="isOrganizer ? '我发布的讲座' : '讲座总数'" :value="overview.totalLectures" suffix="场" />
        </el-col>
        <el-col :span="8">
          <StatCard title="报名人数" :value="overview.totalRegistrations" suffix="人" />
        </el-col>
        <el-col :span="8">
          <StatCard title="签到人数" :value="overview.totalCheckins" suffix="人" />
        </el-col>
        <el-col :span="8">
          <StatCard title="评价总数" :value="overview.totalFeedbacks" suffix="条" />
        </el-col>
        <el-col :span="8">
          <StatCard title="平均到场率" :value="overview.attendanceRate" suffix="%" type="success" />
          <p class="card-hint">签到人数 ÷ 有效报名（含报名未到场）</p>
        </el-col>
        <el-col :span="8">
          <StatCard title="平均评分" :value="overview.avgScore" suffix="分" type="warning" />
        </el-col>
      </el-row>
    </el-card>

    <!-- ================= 分析视图（按需呈现） =================
         指标一次只画一张。四个图并排会让人不知道该看哪儿，
         而且隐藏容器里 echarts 拿不到宽度会画出 0 宽空白图；
         所以这里只保留一个图表容器，切换指标时先 dispose 再重绘。

         主办方（role 2）看不到这一块：这四张图是全站口径（全场地的使用率、
         全站签到时段），主办方打开只会看到"跟自己无关的宏观数据"，
         他要的是自己那几百场讲座的到场率，下面的柱状图已经回答了。 -->
    <el-card v-if="!isOrganizer" shadow="never" class="section">
      <template #header>
        <div class="visual-head">
          <span class="card-title">分析视图</span>
          <el-radio-group v-model="metric" size="small" @change="renderActive">
            <el-radio-button value="status">报名状态分布</el-radio-button>
            <el-radio-button value="lecture">报名 vs 签到</el-radio-button>
            <el-radio-button value="hour">签到时段</el-radio-button>
            <el-radio-button value="venue">场地使用率</el-radio-button>
          </el-radio-group>
        </div>
      </template>
      <p class="metric-hint">
        {{ metricHint }}
        <span class="scope-tip">（分析视图为全站累计口径，不受上方日期筛选影响）</span>
      </p>
      <EmptyState v-if="visualEmpty" type="empty" description="所选指标暂无可展示数据" />
      <div v-show="!visualEmpty" ref="visualRef" class="chart" />
    </el-card>

    <el-card shadow="never" class="section">
      <template #header><span class="card-title">{{ isOrganizer ? '我名下讲座的到场率' : '各讲座到场率' }}</span></template>
      <EmptyState v-if="rateLoading" type="loading" />
      <EmptyState v-else-if="rateError" type="error" description="到场率加载失败">
        <el-button size="small" @click="loadRate">重试</el-button>
      </EmptyState>
      <EmptyState v-else-if="!rateList.length" type="empty" description="暂无到场率数据" />
      <div v-else ref="chartRef" class="chart chart--tall" />
    </el-card>
    <el-card shadow="never" class="section">
      <template #header><span class="card-title">单场讲座统计</span></template>
      <div class="filter-bar">
        <el-input v-model="singleLectureId" placeholder="请输入讲座 ID" clearable style="width: 200px" @keyup.enter="loadSingle" />
        <el-button type="primary" :loading="singleLoading" @click="loadSingle">查询</el-button>
      </div>
      <EmptyState v-if="singleLoading" type="loading" />
      <EmptyState v-else-if="singleError" type="error" description="单场统计加载失败">
        <el-button size="small" @click="loadSingle">重试</el-button>
      </EmptyState>
      <EmptyState v-else-if="!single.lectureId" type="empty" description="输入讲座 ID 查询单场统计" />
      <el-row v-else :gutter="16">
        <el-col :span="8"><StatCard title="报名数" :value="single.registrationCount" suffix="人" /></el-col>
        <el-col :span="8"><StatCard title="签到数" :value="single.checkinCount" suffix="人" /></el-col>
        <el-col :span="8"><StatCard title="到场率" :value="single.attendanceRate" suffix="%" type="success" /></el-col>
        <el-col :span="8"><StatCard title="评价数" :value="single.feedbackCount" suffix="条" /></el-col>
        <el-col :span="8"><StatCard title="平均评分" :value="single.avgScore" suffix="分" type="warning" /></el-col>
      </el-row>
    </el-card>
  </div>
</template>

<script setup>
import { computed, nextTick, onMounted, onUnmounted, reactive, ref } from 'vue'
import * as echarts from 'echarts'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import StatCard from '@/components/StatCard.vue'
import EmptyState from '@/components/EmptyState.vue'
import { getOverview, getAttendanceRate, getLectureStats } from '@/api/stats'
import { useUserStore } from '@/stores/user'
import {
  getCheckinByLecture,
  getCheckinHourly,
  getStatusDistribution,
  getVenueUsage
} from '@/api/statsVisual'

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

/** 主办方（role 2）看到的数字与图表都由后端按「自己名下讲座」过滤，与管理员的全站口径不同 */
const userStore = useUserStore()
const isOrganizer = computed(() => Number(userStore.roleCode) === 2)

const rateList = ref([])
const rateLoading = ref(false)
const rateError = ref(false)
const dateRange = ref(null)

// 单场讲座统计
const singleLectureId = ref('')
const singleLoading = ref(false)
const singleError = ref(false)
const single = reactive({
  lectureId: null,
  lectureTitle: '',
  registrationCount: 0,
  checkinCount: 0,
  attendanceRate: 0,
  feedbackCount: 0,
  avgScore: 0
})

const chartRef = ref(null)
let chartInstance = null

function rangeParams() {
  const params = {}
  if (dateRange.value?.length === 2) {
    params.startDate = dateRange.value[0]
    params.endDate = dateRange.value[1]
  }
  return params
}

async function loadOverview() {
  try {
    const data = await getOverview(rangeParams())
    if (data) Object.assign(overview, data)
  } catch {
    // 拦截器统一提示
  }
}

async function loadRate() {
  rateLoading.value = true
  rateError.value = false
  try {
    const params = rangeParams()
    const data = await getAttendanceRate(params)
    rateList.value = data || []
  } catch {
    rateError.value = true
    rateList.value = []
  } finally {
    rateLoading.value = false
  }
  // 必须等 loading 置 false 之后再 init 图表。
  // 模板里 loading / error / empty / chart 是互斥的 v-if/v-else 链，loading 为 true 时
  // .chart 根本没挂载，此时 chartRef 为 null，renderChart 会静默 return，图表永远空白。
  await nextTick()
  if (rateList.value.length) {
    renderChart()
  } else {
    clearChart()
  }
}

async function loadSingle() {
  const lectureId = Number(singleLectureId.value)
  if (!singleLectureId.value || Number.isNaN(lectureId)) {
    ElMessage.warning("请输入讲座 ID")
    return
  }
  singleLoading.value = true
  singleError.value = false
  try {
    const data = await getLectureStats(lectureId)
    if (data) {
      Object.assign(single, data)
      single.attendanceRate = Number(data.attendanceRate) || 0
      single.avgScore = Number(data.avgScore) || 0
    }
  } catch {
    singleError.value = true
  } finally {
    singleLoading.value = false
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
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      // 讲座标题太长，柱子上只放前 N 字，悬停时用完整标题
      formatter: (items) => {
        const item = items[0]
        const row = rateList.value[item.dataIndex] || {}
        return `${row.lectureTitle || `讲座 ${row.lectureId}`}<br/>到场率 ${item.value}%（${row.checkinCount}/${row.registrationCount} 人）`
      }
    },
    // 讲座标题动辄三十几个字符，横轴放不下（rotate 20 之后仍然糊成一片），
    // 所以改成横向条形图：标题在左侧纵轴上按行排列，最多截到 16 字也不会互相压盖。
    grid: { left: 8, right: 48, top: 8, bottom: 8, containLabel: true },
    xAxis: { type: 'value', max: 100, axisLabel: { formatter: '{value}%' } },
    yAxis: {
      type: 'category',
      inverse: true,
      data: rateList.value.map(
        (item) => item.lectureTitle || `讲座 ${item.lectureId}`
      ),
      axisLabel: {
        // 纵轴宽度有限，超出部分截断，完整标题交给 tooltip
        width: 220,
        overflow: 'truncate',
        fontSize: 11
      }
    },
    series: [
      {
        type: 'bar',
        data: rateList.value.map((item) => Number(item.attendanceRate) || 0),
        barMaxWidth: 18,
        // 柱子右侧直接标数字，省得为了看一个百分比去悬停
        label: { show: true, position: 'right', formatter: '{c}%', fontSize: 11 },
        itemStyle: { borderRadius: [0, 4, 4, 0] }
      }
    ]
  })
}

function loadAll() {
  loadOverview()
  loadRate()
  // 主办方没有分析视图，不再发那四个全站统计请求（省 4 次往返，也不会白算）
  if (!isOrganizer.value) {
    loadVisual()
  }
}

// ==================================================================
// 可视化区（本次新增）：饼图 + 双系列条形图 + 时段柱状图 + 横向条形图
// ==================================================================
// ==================================================================
// 分析视图：四个指标共用一个图表容器，切到哪个才画哪个
// ==================================================================
const pieData = ref([])
const barData = reactive({ titles: [], registered: [], checkedIn: [], rates: [] })
const hourData = ref([])
const venueData = ref([])

const metric = ref('status')
const visualRef = ref(null)
let visualChart = null

/** 图表色板：低饱和、明度接近，跟界面那套墨色主色是一家人。
    不用 ECharts 默认的 #5470c6 / #91cc75 —— 那两个色饱和度太高，
    图一出来整页就被拉回"默认模板"的观感。 */
const PALETTE = ['#3f5a86', '#4f7a68', '#b58a3c', '#a8514a', '#8c9691', '#7d94b5', '#c3a06a', '#6f8286']

const METRIC_HINT = {
  status: '按报名单当前状态统计，互斥不叠加（每人只计一次）：「待签到」是已占名额但还没签到，不等于全部报名；「未到场」是报名后最终没来。',
  lecture: '每场讲座的报名与签到并排：柱高差就是报名了但没来的人。',
  hour: '签到集中在几点 —— 决定工作人员提前多久到位、门什么时候开。',
  venue: '平均每场上座率 = 平均每场报名 ÷ 容量：低于 30% 说明场地挑大了，可以换小教室。'
}

const metricHint = computed(() => METRIC_HINT[metric.value] || '')

/** 当前指标有没有数据；没数据时只显示空状态，不去 init 一个 0 宽的图 */
const visualEmpty = computed(() => {
  if (metric.value === 'status') return !pieData.value.length
  if (metric.value === 'lecture') return !barData.titles.length
  if (metric.value === 'hour') return !hourData.value.length
  return !venueData.value.length
})

async function loadVisual() {
  // 四个接口并行拉，任何一个失败只影响自己那个指标
  const [status, byLecture, hourly, usage] = await Promise.allSettled([
    getStatusDistribution(),
    getCheckinByLecture(8),
    getCheckinHourly(),
    getVenueUsage()
  ])
  if (status.status === 'fulfilled') pieData.value = status.value || []
  if (byLecture.status === 'fulfilled') {
    Object.assign(barData, {
      titles: byLecture.value?.titles || [],
      registered: byLecture.value?.registered || [],
      checkedIn: byLecture.value?.checkedIn || [],
      rates: byLecture.value?.rates || []
    })
  }
  if (hourly.status === 'fulfilled') hourData.value = hourly.value || []
  if (usage.status === 'fulfilled') venueData.value = usage.value || []

  await nextTick()
  renderActive()
}

/** 按当前指标生成 option。纯函数，不碰 DOM，方便以后加第五个指标 */
function buildOption() {
  if (metric.value === 'status') {
    return {
      color: PALETTE,
      tooltip: { trigger: 'item', formatter: '{b}：{c} 人（{d}%）' },
      legend: { bottom: 0, itemWidth: 10, itemHeight: 10, textStyle: { fontSize: 12 } },
      series: [
        {
          type: 'pie',
          radius: ['42%', '66%'],
          center: ['50%', '44%'],
          avoidLabelOverlap: true,
          itemStyle: { borderColor: '#fff', borderWidth: 2 },
          label: { formatter: '{b}\n{c}', fontSize: 11 },
          data: pieData.value.map((item) => ({ name: item.name, value: item.value }))
        }
      ]
    }
  }

  if (metric.value === 'lecture') {
    return {
      color: ['#9aa9bd', '#4f7a68'],
      tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
      legend: { top: 0, itemWidth: 12, itemHeight: 8 },
      grid: { left: 40, right: 16, top: 36, bottom: 56 },
      xAxis: {
        type: 'category',
        data: barData.titles,
        axisLabel: { interval: 0, rotate: 24, fontSize: 11 }
      },
      yAxis: { type: 'value', minInterval: 1 },
      series: [
        {
          name: '报名',
          type: 'bar',
          barGap: '12%',
          barWidth: '32%',
          data: barData.registered,
          itemStyle: { borderRadius: [3, 3, 0, 0] }
        },
        {
          name: '签到',
          type: 'bar',
          barWidth: '32%',
          data: barData.checkedIn,
          itemStyle: { borderRadius: [3, 3, 0, 0] }
        }
      ]
    }
  }

  if (metric.value === 'hour') {
    return {
      tooltip: { trigger: 'axis', valueFormatter: (v) => `${v} 人` },
      grid: { left: 40, right: 16, top: 24, bottom: 36 },
      xAxis: { type: 'category', data: hourData.value.map((item) => item.label) },
      yAxis: { type: 'value', minInterval: 1 },
      series: [
        {
          type: 'bar',
          barWidth: '46%',
          data: hourData.value.map((item) => item.value),
          itemStyle: {
            borderRadius: [4, 4, 0, 0],
            color: new echarts.graphic.LinearGradient(0, 0, 0, 1, [
              { offset: 0, color: '#7d94b5' },
              { offset: 1, color: '#3f5a86' }
            ])
          }
        }
      ]
    }
  }

  // 场地使用率：25 个场地横向条形图会很挤，这里只展示用得最多的前 10 个
  const top = [...venueData.value].sort((a, b) => b.usageRate - a.usageRate).slice(0, 10)
  return {
    tooltip: {
      trigger: 'axis',
      axisPointer: { type: 'shadow' },
      formatter: (params) => {
        const item = top[params[0].dataIndex]
        return `${item.venueName}<br/>容量 ${item.capacity} 人 · 座位 ${item.seatCount}<br/>已排讲座 ${item.lectureCount} 场<br/>平均每场报名 ${item.avgRegistered} 人 · 上座率 ${item.usageRate}%`
      }
    },
    grid: { left: 108, right: 48, top: 16, bottom: 24 },
    xAxis: { type: 'value', max: 100, axisLabel: { formatter: '{value}%' } },
    yAxis: { type: 'category', data: top.map((item) => item.venueName), axisLabel: { fontSize: 11 } },
    series: [
      {
        type: 'bar',
        barWidth: '52%',
        data: top.map((item) => item.usageRate),
        label: { show: true, position: 'right', formatter: '{c}%', fontSize: 11 },
        itemStyle: {
          borderRadius: [0, 4, 4, 0],
          /* 单色。横向条形本来就是"长度编码"，再叠一层蓝绿渐变只会让人
             以为颜色也在表达什么；颜色留给告警（使用率过低）再上 */
          color: '#46688c'
        }
      }
    ]
  }
}

/** 切指标、拉完数据都走这里：先销毁旧实例，否则 setOption 会叠加上一张图 */
function renderActive() {
  if (!visualRef.value) return
  if (visualChart) {
    visualChart.dispose()
    visualChart = null
  }
  if (visualEmpty.value) return
  visualChart = echarts.init(visualRef.value)
  visualChart.setOption(buildOption(), true)
}

function onResize() {
  chartInstance?.resize()
  visualChart?.resize()
}

onMounted(() => {
  loadAll()
  window.addEventListener('resize', onResize)
})

onUnmounted(() => {
  window.removeEventListener('resize', onResize)
  chartInstance?.dispose()
  chartInstance = null
  visualChart?.dispose()
  visualChart = null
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

.chart--sm {
  height: 280px;
}

/* 横向条形图：最多 15 根柱子，每根至少留 26px 才能放下讲座标题 */
.chart--tall {
  height: 440px;
}

.visual-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.metric-hint {
  margin: 0 0 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.scope-tip {
  color: var(--el-text-color-placeholder);
}

/* 指标卡行：StatCard 自带 height:100%，会撑满整列把紧跟其后的口径说明挤到卡片外被裁掉，
   所以这一行改成 flex 列 + 卡片 flex:1，说明文字留在卡片下方、仍在白色卡片里可见 */
.overview-row :deep(.el-col) {
  display: flex;
  flex-direction: column;
}

.overview-row :deep(.stat-card) {
  height: auto;
  flex: 1;
}

.card-hint {
  margin: 6px 0 0 2px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.fill {
  height: 100%;
}
</style>
