<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h3 class="page-title">场地路线</h3>
        <p class="text-muted" style="margin: 0">
          入场、退场、紧急疏散、洗手间四条路线一图看清；看不清图就看下面的文字指引。
        </p>
      </div>
    </div>

    <el-card shadow="never" class="picker-bar">
      <el-form :inline="true" @submit.prevent>
        <el-form-item label="场地">
          <el-select v-model="venueId" filterable placeholder="选择场地" style="width: 240px" @change="onVenueChange">
            <el-option
              v-for="venue in venues"
              :key="venue.id"
              :label="`${venue.name}（${venue.typeName} · ${venue.capacity} 人）`"
              :value="venue.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="显示">
          <el-checkbox-group v-model="visibleTypes">
            <el-checkbox-button v-for="type in displayTypes" :key="type.value" :value="type.value">
              {{ type.label }}
            </el-checkbox-button>
          </el-checkbox-group>
        </el-form-item>
      </el-form>

      <!-- 座位级路线：每个人的座位不同，进场和散场的走法也不同 -->
      <el-form :inline="true" @submit.prevent>
        <el-form-item label="按座位算路线">
          <el-select
            v-model="routeLectureId"
            filterable
            clearable
            placeholder="选一场已报名的讲座"
            style="width: 280px"
            :loading="lectureLoading"
          >
            <el-option
              v-for="item in myLectures"
              :key="item.lectureId"
              :label="item.lectureTitle"
              :value="item.lectureId"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="座位号">
          <el-input v-model="seatNoInput" placeholder="如 A1 / B12" clearable style="width: 130px" @keyup.enter="loadSeatRoute" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Position" :loading="seatRouteLoading" @click="loadSeatRoute">
            算出当前选择路线
          </el-button>
        </el-form-item>
      </el-form>

      <el-alert
        v-if="seatRoute"
        type="success"
        :closable="false"
        show-icon
        :title="`${seatRoute.seatNo}（${seatRoute.positionDesc}）：入场走${seatRoute.entry.doorName}、出场走${seatRoute.exit.doorName}`"
      />
    </el-card>

    <EmptyState v-if="loading" type="loading" />
    <EmptyState v-else-if="!venueId" type="empty" description="先选择一个场地" />

    <el-row v-else :gutter="16">
      <el-col :xs="24" :lg="15">
        <el-card shadow="never">
          <template #header>
            <div class="map-head">
              <span class="card-title">{{ currentVenueName }} · 平面示意</span>
              <span class="text-muted" style="font-size: 12px">
                <template v-if="currentGrid.rows && currentGrid.cols">
                  {{ currentGrid.rows }} 排 × {{ currentGrid.cols }} 列 · {{ currentGrid.rows * currentGrid.cols }} 个座位 ·
                </template>示意图，非严格比例
              </span>
            </div>
          </template>

          <!-- 100×100 归一化画布：室内区域 + 讲台 + 门 + 路线折线 -->
          <svg class="map" viewBox="0 0 100 100" preserveAspectRatio="xMidYMid meet">
            <!-- 房间 -->
            <rect x="6" y="8" width="88" height="84" rx="3" class="map-room" />
            <!-- 讲台 / 屏幕 -->
            <rect x="26" y="12" width="48" height="9" rx="2" class="map-stage" />
            <text x="50" y="18.2" class="map-stage-text">讲台 / 屏幕</text>

            <!-- 始终按当前场地的真实排布画座位格：rows × cols 随所选教室变化，行间留缝可走过道 -->
            <g v-if="seatCells.length" class="map-seat-grid">
              <rect
                v-for="cell in seatCells"
                :key="cell.key"
                :x="cell.x"
                :y="cell.y"
                :width="cell.w"
                :height="cell.h"
                rx="0.6"
                :class="{ selected: cell.selected }"
              />
            </g>

            <!-- 门：西门/东门在左右墙上（y≈70），正门在后墙中间（y=92） -->
            <g class="map-doors">
              <rect x="4" y="64" width="4" height="12" rx="1" />
              <rect x="92" y="64" width="4" height="12" rx="1" />
              <rect x="46" y="90" width="8" height="4" rx="1" />
            </g>
            <text x="12" y="61" class="map-door-text">西门</text>
            <text x="88" y="61" class="map-door-text">东门</text>
            <text x="50" y="98.5" class="map-door-text">正门</text>

            <!-- 所选座位：外圈高亮 + 整格高亮，和普通座位一眼区分 -->
            <rect
              v-if="selectedCell"
              :x="selectedCell.x - 0.35"
              :y="selectedCell.y - 0.35"
              :width="Number(selectedCell.w) + 0.7"
              :height="Number(selectedCell.h) + 0.7"
              rx="0.8"
              class="map-seat-halo"
            />

            <!-- 场地级路线不再凭空画折线：没有具体座位时端点没有意义，路线只按所选座位计算 -->

            <!-- 座位级路线：每条都从所选座位出发或到达座位，另一端落在门上；只走过道与排间空隙 -->
            <g v-if="seatRoute">
              <g v-for="line in seatLines" :key="line.routeType">
                <polyline
                  :points="toPointsOf(line.points)"
                  fill="none"
                  :stroke="line.color"
                  stroke-width="0.55"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  :stroke-dasharray="dashOf(line)"
                />
                <!-- 门这一端的端点标记 -->
                <circle
                  :cx="doorEndOf(line).x"
                  :cy="doorEndOf(line).y"
                  r="0.9"
                  :fill="line.color"
                  stroke="#fff"
                  stroke-width="0.22"
                />
              </g>
            </g>

            <!-- 所选座位：高亮格 + 红点 + 座位号（未算路线时也按输入的座位号实时高亮） -->
            <g v-if="highlightSeat">
              <circle :cx="seatPoint.x" :cy="seatPoint.y" r="0.7" fill="#a8514a" stroke="#fff" stroke-width="0.25" />
              <text :x="seatPoint.x" :y="seatPoint.y - 2.2" class="map-seat-text">{{ highlightSeat.seatNo }}</text>
            </g>
          </svg>

          <div class="legend">
            <span v-for="type in displayTypes" :key="type.value">
              <i class="dot" :style="{ background: type.color }" />{{ type.label }}
            </span>
            <template v-if="seatRoute">
              <span class="text-muted">{{ seatRoute.seatNo }} 已高亮；每条路线两端分别是所选座位和门</span>
            </template>
            <template v-else-if="highlightSeat">
              <span class="text-muted">已高亮所选座位 {{ highlightSeat.seatNo }}，点击「算出当前选择路线」显示路线（端点：座位 ↔ 门）</span>
            </template>
            <template v-else>
              <span class="text-muted">输入座位号会先高亮位置，点击「算出当前选择路线」显示路线（端点：座位 ↔ 门）</span>
            </template>
          </div>
        </el-card>
      </el-col>

      <el-col :xs="24" :lg="9">
        <template v-if="seatRoute">
          <el-card v-for="line in seatLines" :key="line.routeType" shadow="never" class="route-card">
            <div class="route-head">
              <span class="route-color" :style="{ background: line.color }" />
              <div>
                <div class="route-name">{{ line.name }} · {{ line.doorName }}</div>
                <el-tag size="small" effect="plain">{{ seatRoute.positionDesc }}</el-tag>
              </div>
            </div>
            <p class="route-direction">{{ line.direction }}</p>
            <p class="route-distance">约 {{ line.distanceMeters }} 米</p>
          </el-card>
          <el-empty v-if="!seatLines.length" description="当前筛选下没有路线" />
          <el-alert
            type="info"
            :closable="false"
            show-icon
            title="路线全部按所选座位实时计算：端点为所选座位与门，只走过道和排间空隙，不横穿其他座位；入场与退场走相反一侧过道，不会对撞。"
          />
        </template>

        <template v-else>
          <el-card v-for="route in shownRoutes" :key="'c' + route.id" shadow="never" class="route-card">
            <div class="route-head">
              <span class="route-color" :style="{ background: route.color }" />
              <div>
                <div class="route-name">{{ route.name }}</div>
                <el-tag size="small" effect="plain">{{ route.routeTypeName }}</el-tag>
              </div>
            </div>
            <p class="route-direction">{{ route.direction || '主办方暂未填写文字指引' }}</p>
          </el-card>
          <el-empty v-if="!shownRoutes.length" description="当前筛选下没有路线" />
        </template>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Position } from '@element-plus/icons-vue'
import EmptyState from '@/components/EmptyState.vue'
import { getLectureVenue, getSeatRoute, getVenue, getVenueRoutes, listVenues } from '@/api/venue'
import { getMyRegistrations } from '@/api/registration'

/**
 * 场地路线页（三种角色都能看）。
 *
 * 两条链路：
 * 1. 场地级：库里存好的文字指引，回答"这栋楼的门和疏散/洗手间在哪"；
 * 2. 座位级：按所选座位（如 B3）实时算出的入场入座 / 退场 / 紧急疏散 / 洗手间路线，
 *    每条路线两端固定为「所选座位」与「一扇门」，沿过道和排间空隙走，不横穿其他座位。
 */
/* 路线配色：跟界面同一套低饱和色，靠"色相"区分功能而不是靠"亮"。
   紧急疏散是唯一用砖红的，因为在图上是真的需要第一眼被看到 */
const routeTypes = [
  { value: 'ENTRY', label: '入场', color: '#3f5a86' },
  { value: 'SEAT', label: '入座', color: '#4f7a68' },
  { value: 'EXIT', label: '退场', color: '#7d94b5' },
  { value: 'EMERGENCY', label: '紧急疏散', color: '#a8514a' },
  { value: 'TOILET', label: '洗手间', color: '#b58a3c' }
]

const route = useRoute()
const venues = ref([])
const venueId = ref(null)
const routes = ref([])
const loading = ref(false)
const visibleTypes = ref(['ENTRY', 'EXIT', 'TOILET', 'EMERGENCY'])

// ---------------- 座位级路线 ----------------
const myLectures = ref([])
const lectureLoading = ref(false)
const routeLectureId = ref(null)
const seatNoInput = ref('')
const seatRoute = ref(null)
const seatRouteForLecture = ref(null)
const seatRouteLoading = ref(false)
/** 座位级模式下当前讲座所在场地（含 gridRows / gridCols，用来画真实座位网格） */
const currentVenue = ref(null)

/**
 * 当前场地的真实排布（行×列），和后端 seatRoute 用的是同一套坐标常量：
 * 座位区 x 24~76、y 30~82，讲台在上方，门在左右墙 y≈70 和后墙中间 y=92。
 */
const SEAT_LEFT = 24
const SEAT_WIDTH = 52
const SEAT_TOP = 30
const SEAT_HEIGHT = 52

/** "显示"里没有独立的「入座」，入场路线本身就走到座位，始终合并叫「入场入座」 */
const displayTypes = computed(() =>
  routeTypes
    .filter((item) => item.value !== 'SEAT')
    .map((item) => (item.value === 'ENTRY' ? { ...item, label: '入场入座' } : item))
)

/** 座位级路线：按勾选的显示类型过滤，每条都来自后端按当前座位实时计算的结果 */
const seatLines = computed(() => {
  const data = seatRoute.value
  if (!data) return []
  const all = data.routes?.length
    ? data.routes
    : [
        data.entry ? { ...data.entry, routeType: 'ENTRY' } : null,
        data.exit ? { ...data.exit, routeType: 'EXIT' } : null
      ].filter(Boolean)
  return all.filter((line) => visibleTypes.value.includes(line.routeType))
})

const currentVenueName = computed(
  () => venues.value.find((item) => item.id === venueId.value)?.name || ''
)

const currentGrid = computed(() => {
  const venue =
    venues.value.find((item) => item.id === venueId.value) ||
    (seatRoute.value ? currentVenue.value : null)
  return { rows: Number(venue?.gridRows) || 0, cols: Number(venue?.gridCols) || 0 }
})

/**
 * 当前高亮的座位：已算路线时用后端返回的座位；未算路线时按输入框里的座位号（如 B3）
 * 实时解析成排/列并在图上高亮，只有点击「算出当前选择路线」后才画路线。
 */
const highlightSeat = computed(() => {
  const data = seatRoute.value
  if (data) return { rowNo: data.rowNo, colNo: data.colNo, seatNo: data.seatNo }
  const { rows, cols } = currentGrid.value
  if (!rows || !cols) return null
  const m = String(seatNoInput.value || '').trim().toUpperCase().match(/^([A-Z]+)(\d+)$/)
  if (!m) return null
  let row = 0
  for (const ch of m[1]) row = row * 26 + (ch.charCodeAt(0) - 64)
  const col = Number(m[2])
  if (row < 1 || row > rows || col < 1 || col > cols) return null
  return { rowNo: row, colNo: col, seatNo: `${m[1]}${col}` }
})

/** 所选座位在图上的落点：与后端同一个格子中心公式，和座位格高亮严格对齐 */
const seatPoint = computed(() => {
  const seat = highlightSeat.value
  const { rows, cols } = currentGrid.value
  if (seat && rows && cols) {
    return {
      x: SEAT_LEFT + (seat.colNo - 0.5) * (SEAT_WIDTH / cols),
      y: SEAT_TOP + (seat.rowNo - 0.5) * (SEAT_HEIGHT / rows)
    }
  }
  return { x: 0, y: 0 }
})

const seatCells = computed(() => {
  const { rows, cols } = currentGrid.value
  if (!rows || !cols) return []
  const slotW = SEAT_WIDTH / cols
  const slotH = SEAT_HEIGHT / rows
  // 行与行之间留出明显的缝（路线只走缝里，不压到座位），列之间留细缝区分座位
  const padX = slotW * 0.15
  const padY = slotH * 0.16
  const selected = highlightSeat.value
  const cells = []
  for (let r = 1; r <= rows; r += 1) {
    for (let c = 1; c <= cols; c += 1) {
      cells.push({
        key: `${r}-${c}`,
        x: (SEAT_LEFT + (c - 1) * slotW + padX).toFixed(2),
        y: (SEAT_TOP + (r - 1) * slotH + padY).toFixed(2),
        w: (slotW - padX * 2).toFixed(2),
        h: (slotH - padY * 2).toFixed(2),
        selected: Boolean(selected && selected.rowNo === r && selected.colNo === c)
      })
    }
  }
  return cells
})

const selectedCell = computed(() => seatCells.value.find((cell) => cell.selected) || null)

const shownRoutes = computed(() =>
  routes.value.filter((item) => visibleTypes.value.includes(item.routeType))
)

function toPointsOf(points) {
  return (points || []).map((point) => `${point.x},${point.y}`).join(' ')
}

/** 不同路线用不同虚线样式区分，入场是实线 */
function dashOf(line) {
  switch (line.routeType) {
    case 'EXIT':
      return '3 1.6'
    case 'EMERGENCY':
      return '1.8 1.2'
    case 'TOILET':
      return '0.9 1.4'
    default:
      return undefined
  }
}

/** 路线两端分别是座位和门，取离座位远的那一端作为门端点画标记 */
function doorEndOf(line) {
  const points = line.points || []
  if (!points.length) return { x: 0, y: 0 }
  const first = points[0]
  const last = points[points.length - 1]
  const seat = seatPoint.value
  const dFirst = (first.x - seat.x) ** 2 + (first.y - seat.y) ** 2
  const dLast = (last.x - seat.x) ** 2 + (last.y - seat.y) ** 2
  return dFirst >= dLast ? first : last
}

async function loadRoutes() {
  if (!venueId.value) return
  loading.value = true
  routes.value = []
  try {
    routes.value = await getVenueRoutes(venueId.value)
  } finally {
    loading.value = false
  }
}

async function loadMyLectures() {
  lectureLoading.value = true
  try {
    const page = await getMyRegistrations({ pageNum: 1, pageSize: 50 })
    myLectures.value = page.records || []
  } catch {
    myLectures.value = []
  } finally {
    lectureLoading.value = false
  }
}

async function loadSeatRoute() {
  if (!routeLectureId.value) {
    ElMessage.warning('请先选择一场讲座')
    return
  }
  if (!seatNoInput.value) {
    ElMessage.warning('请输入座位号，如 A1')
    return
  }
  seatRouteLoading.value = true
  try {
    const lectureId = routeLectureId.value
    const data = await getSeatRoute(lectureId, seatNoInput.value.trim().toUpperCase())
    // 地图上的场地先跟着讲座切好，再落 seatRoute，避免座位格/高亮用错场地的行列数
    await syncVenueOfLecture(lectureId)
    seatRoute.value = data
    seatRouteForLecture.value = lectureId
  } catch {
    seatRoute.value = null
    seatRouteForLecture.value = null
  } finally {
    seatRouteLoading.value = false
  }
}

/** 把地图切到讲座所在场地（含真实排布 rows×cols），场地不在下拉列表里时临时补进去 */
async function syncVenueOfLecture(lectureId) {
  try {
    const venue = await getLectureVenue(lectureId)
    if (!venue) return
    const matched =
      venues.value.find((item) => item.id === venue.id) || (await getVenue(venue.id))
    if (!matched) return
    currentVenue.value = matched
    if (!venues.value.some((item) => item.id === matched.id)) {
      venues.value = [...venues.value, matched]
    }
    venueId.value = matched.id
    routes.value = await getVenueRoutes(matched.id)
  } catch {
    /* 讲座未安排场地等情况不影响当前示意图 */
  }
}

/** 换讲座：旧座位的路线立即清掉，示意图跟着切到新讲座的场地等再算 */
watch(routeLectureId, (id) => {
  if (seatRoute.value && seatRouteForLecture.value === id) return
  seatRoute.value = null
  seatRouteForLecture.value = null
  if (id) syncVenueOfLecture(id)
})

/** 改了座位号：旧座位的路线不再对应当前输入，先撤掉路线只高亮新座位，等再次点击算出 */
watch(seatNoInput, (val) => {
  if (seatRoute.value && String(val || '').trim().toUpperCase() !== seatRoute.value.seatNo) {
    seatRoute.value = null
    seatRouteForLecture.value = null
  }
})

/** 手动切换场地时，之前按另一个场地座位算的路线必须清掉，避免图和场地对不上 */
async function onVenueChange() {
  seatRoute.value = null
  seatRouteForLecture.value = null
  currentVenue.value = null
  await loadRoutes()
}

async function init() {
  loading.value = true
  try {
    venues.value = await listVenues({})
    await loadMyLectures()
    if (venues.value.length) {
      venueId.value = venues.value[0].id
      loading.value = false
      await loadRoutes()
    }
    // 从选座页带过来的 lectureId + seatNo：直接算好这个座位的路线
    if (route.query.lectureId) {
      routeLectureId.value = Number(route.query.lectureId)
      seatNoInput.value = String(route.query.seatNo || '')
      if (seatNoInput.value) await loadSeatRoute()
    }
  } finally {
    loading.value = false
  }
}

onMounted(init)
</script>

<style scoped>
.picker-bar {
  margin-bottom: 16px;
}

.picker-bar :deep(.el-form-item) {
  margin-bottom: 8px;
}

.map-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.map {
  width: 100%;
  max-height: 460px;
  background: #fbfcfe;
  border-radius: 10px;
}

.map-room {
  fill: #ffffff;
  stroke: #d9e1ec;
  stroke-width: 0.5;
}

.map-stage {
  fill: #eef2f8;
  stroke: #cfd9e6;
  stroke-width: 0.3;
}

.map-stage-text {
  font-size: 3.2px;
  fill: #7b8798;
  text-anchor: middle;
  letter-spacing: 0.6px;
}

.map-doors rect {
  fill: #b7c3cf;
}

/* 座位格用暖中性色，不用淡蓝：整张图要读的是"位置和路径"，
   底色越淡越中性，路线颜色才压得住 */
.map-seat-grid rect {
  fill: #f2f4f0;
  stroke: #dfe3dc;
  stroke-width: 0.2;
}

/* 所选座位整格高亮 + 外圈，配红点与座位号标签 */
.map-seat-grid rect.selected {
  fill: #eed6cf;
  stroke: #a8514a;
  stroke-width: 0.6;
}

.map-seat-halo {
  fill: rgba(168, 81, 74, 0.14);
  stroke: #a8514a;
  stroke-width: 0.35;
  pointer-events: none;
}

.map-door-text {
  font-size: 2.8px;
  fill: #8b958f;
  text-anchor: middle;
}

.legend {
  display: flex;
  flex-wrap: wrap;
  gap: 14px;
  margin-top: 12px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.dot {
  display: inline-block;
  width: 10px;
  height: 3px;
  border-radius: 2px;
  margin-right: 4px;
  vertical-align: middle;
}

.route-card {
  margin-bottom: 12px;
}

.route-head {
  display: flex;
  align-items: flex-start;
  gap: 10px;
}

.route-color {
  width: 4px;
  height: 34px;
  border-radius: 2px;
  flex-shrink: 0;
}

.route-name {
  font-size: 14px;
  font-weight: 600;
  margin-bottom: 4px;
}

.route-direction {
  margin: 10px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
}

.route-distance {
  margin: 6px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.map-seat-text {
  font-size: 2.6px;
  font-weight: 700;
  fill: #c0392b;
  text-anchor: middle;
  paint-order: stroke;
  stroke: #ffffff;
  stroke-width: 0.6px;
}
</style>
