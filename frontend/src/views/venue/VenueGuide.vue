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
          <el-select v-model="venueId" filterable placeholder="选择场地" style="width: 260px" @change="loadRoutes">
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
            <el-checkbox-button v-for="type in routeTypes" :key="type.value" :value="type.value">
              {{ type.label }}
            </el-checkbox-button>
          </el-checkbox-group>
        </el-form-item>
      </el-form>
    </el-card>

    <EmptyState v-if="loading" type="loading" />
    <EmptyState v-else-if="!venueId" type="empty" description="先选择一个场地" />

    <el-row v-else :gutter="16">
      <el-col :xs="24" :lg="15">
        <el-card shadow="never">
          <template #header>
            <div class="map-head">
              <span class="card-title">{{ currentVenueName }} · 平面示意</span>
              <span class="text-muted" style="font-size: 12px">示意图，非严格比例</span>
            </div>
          </template>

          <!-- 100×100 归一化画布：室内区域 + 讲台 + 门 + 路线折线 -->
          <svg class="map" viewBox="0 0 100 100" preserveAspectRatio="xMidYMid meet">
            <!-- 房间 -->
            <rect x="6" y="8" width="88" height="84" rx="3" class="map-room" />
            <!-- 讲台 / 屏幕 -->
            <rect x="26" y="12" width="48" height="9" rx="2" class="map-stage" />
            <text x="50" y="18.2" class="map-stage-text">讲台 / 屏幕</text>

            <!-- 座位区示意：三块区域，只是位置参照，不复刻真实排布 -->
            <g class="map-zones">
              <rect x="24" y="28" width="52" height="14" rx="2" />
              <rect x="24" y="46" width="52" height="18" rx="2" />
              <rect x="24" y="68" width="52" height="12" rx="2" />
            </g>
            <text x="50" y="36.5" class="map-zone-text">前区</text>
            <text x="50" y="56.5" class="map-zone-text">中区</text>
            <text x="50" y="75.5" class="map-zone-text">后区</text>

            <!-- 门：左上门/右下门/正门，仅作方位参照 -->
            <g class="map-doors">
              <rect x="4" y="80" width="4" height="10" rx="1" />
              <rect x="92" y="78" width="4" height="12" rx="1" />
            </g>
            <text x="9" y="98" class="map-door-text">西门 / 正门</text>
            <text x="70" y="98" class="map-door-text">东门 / 后门</text>

            <!-- 路线 -->
            <g v-for="route in shownRoutes" :key="route.id">
              <polyline
                :points="toPoints(route)"
                fill="none"
                :stroke="route.color"
                stroke-width="1.6"
                stroke-linecap="round"
                stroke-linejoin="round"
                stroke-dasharray="3 2"
                class="route-line"
              />
              <circle
                :cx="route.points[0].x"
                :cy="route.points[0].y"
                r="1.6"
                :fill="route.color"
                class="route-start"
              />
              <circle
                :cx="route.points[route.points.length - 1].x"
                :cy="route.points[route.points.length - 1].y"
                r="2.4"
                fill="#fff"
                :stroke="route.color"
                stroke-width="1.4"
              />
            </g>
          </svg>

          <div class="legend">
            <span v-for="type in routeTypes" :key="type.value">
              <i class="dot" :style="{ background: type.color }" />{{ type.label }}
            </span>
            <span class="text-muted">实心点＝起点，空心圈＝终点</span>
          </div>
        </el-card>
      </el-col>

      <el-col :xs="24" :lg="9">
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
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import EmptyState from '@/components/EmptyState.vue'
import { getVenueRoutes, listVenues } from '@/api/venue'

/**
 * 场地路线页（三种角色都能看）。
 *
 * 为什么不用真实平面图：一是没有素材，二是路线点存在库里（path_json），
 * 用 SVG 折线画出来可以跟着座位区一起缩放、还能按类型隐藏，
 * 主办方改一条路线只需要改坐标，不用重新画图。
 */
const routeTypes = [
  { value: 'ENTRY', label: '入场', color: '#409EFF' },
  { value: 'SEAT', label: '入座', color: '#36CFC9' },
  { value: 'EXIT', label: '退场', color: '#67C23A' },
  { value: 'EMERGENCY', label: '紧急疏散', color: '#F56C6C' },
  { value: 'TOILET', label: '洗手间', color: '#E6A23C' }
]

const venues = ref([])
const venueId = ref(null)
const routes = ref([])
const loading = ref(false)
const visibleTypes = ref(['ENTRY', 'EXIT', 'TOILET', 'EMERGENCY'])

const currentVenueName = computed(
  () => venues.value.find((item) => item.id === venueId.value)?.name || ''
)

const shownRoutes = computed(() =>
  routes.value.filter((route) => visibleTypes.value.includes(route.routeType))
)

function toPoints(route) {
  return route.points.map((point) => `${point.x},${point.y}`).join(' ')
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

async function init() {
  loading.value = true
  try {
    venues.value = await listVenues({})
    if (venues.value.length) {
      venueId.value = venues.value[0].id
      loading.value = false
      await loadRoutes()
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

.map-zones rect {
  fill: #f6f9fd;
  stroke: #e3ebf5;
  stroke-width: 0.3;
  stroke-dasharray: 1.2 1;
}

.map-zone-text {
  font-size: 3px;
  fill: #a8b3c4;
  text-anchor: middle;
}

.map-doors rect {
  fill: #a9c4e6;
}

.map-door-text {
  font-size: 2.8px;
  fill: #93a1b5;
  text-anchor: middle;
}

.route-line {
  animation: dash 18s linear infinite;
}

@keyframes dash {
  to {
    stroke-dashoffset: -60;
  }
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
</style>
