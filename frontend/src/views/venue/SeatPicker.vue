<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h3 class="page-title">选座位</h3>
        <p class="text-muted" style="margin: 0">
          先报名再选座。不想纠结就点「随机分配」，系统从空位里挑一个给你。
        </p>
      </div>
    </div>

    <el-card shadow="never" class="picker-bar">
      <el-form :inline="true" @submit.prevent>
        <el-form-item label="我的讲座">
          <el-select
            v-model="lectureId"
            filterable
            placeholder="选择一场已报名的讲座"
            style="width: 320px"
            :loading="listLoading"
            @change="loadSeatMap"
          >
            <el-option
              v-for="item in myLectures"
              :key="item.lectureId"
              :label="`${item.lectureTitle} · ${item.lectureStartTime || ''}`"
              :value="item.lectureId"
            />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="MagicStick" :loading="acting" :disabled="!seatMap" @click="doRandom">
            随机分配
          </el-button>
          <el-button :icon="RefreshLeft" :disabled="!seatMap || !seatMap.mySeatNo" @click="doRelease">
            取消选座
          </el-button>
          <el-button text :icon="Refresh" @click="loadSeatMap">刷新</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <EmptyState v-if="!lectureId" type="empty" description="先在上方选择一场已报名的讲座" />
    <EmptyState v-else-if="loading" type="loading" />

    <el-row v-else-if="seatMap" :gutter="16">
      <el-col :xs="24" :lg="17">
        <el-card shadow="never">
          <div class="hall-head">
            <div>
              <span class="hall-name">{{ seatMap.venueName }}</span>
              <el-tag size="small" effect="plain" style="margin-left: 8px">{{ seatMap.venueTypeName }}</el-tag>
            </div>
            <span class="text-muted" style="font-size: 12px">
              {{ seatMap.rows }} 行 × {{ seatMap.cols }} 列 · 容量 {{ seatMap.capacity }} 人
            </span>
          </div>

          <div class="stage">讲台 / 屏幕</div>

          <div class="seat-grid" :style="gridStyle">
            <button
              v-for="seat in seatMap.seats"
              :key="seat.seatNo"
              class="seat"
              :class="['seat--' + seat.state.toLowerCase(), { 'seat--clickable': seat.state === 'AVAILABLE' }]"
              :disabled="seat.state !== 'AVAILABLE'"
              :title="seat.positionDesc || seat.seatNo"
              @click="doClaim(seat.seatNo)"
            >
              {{ seat.colNo }}
            </button>
          </div>

          <div class="legend">
            <span><i class="dot dot--available" />可选 {{ seatMap.availableCount }}</span>
            <span><i class="dot dot--mine" />我的座位</span>
            <span><i class="dot dot--occupied" />已被选 {{ seatMap.occupiedCount }}</span>
            <span><i class="dot dot--disabled" />停用</span>
          </div>
        </el-card>
      </el-col>

      <el-col :xs="24" :lg="7">
        <el-card shadow="never" class="my-card">
          <template #header><span class="card-title">我的座位</span></template>
          <div v-if="seatMap.mySeatNo" class="my-seat">
            <div class="my-seat-no">{{ seatMap.mySeatNo }}</div>
            <!-- 座位号是小表里的编号，位置描述才是进场后真正照着走的说法 -->
            <div v-if="seatMap.mySeatPosition" class="my-seat-position">{{ seatMap.mySeatPosition }}</div>
            <el-tag size="small" :type="seatMap.mySeatAssignType === 'RANDOM' ? 'info' : 'success'" effect="plain">
              {{ seatMap.mySeatAssignType === 'RANDOM' ? '系统随机分配' : '自己挑选' }}
            </el-tag>
            <p class="text-muted" style="font-size: 12px; margin-top: 8px">
              从「{{ seatMap.mySeatPosition || seatMap.mySeatNo }}」进场后按区找、按排找、按列坐。
            </p>
          </div>
          <el-empty v-else :image-size="60" description="还没有选座" />

          <el-divider />

          <el-descriptions :column="1" size="small">
            <el-descriptions-item label="可选座位">{{ seatMap.availableCount }}</el-descriptions-item>
            <el-descriptions-item label="已被选">{{ seatMap.occupiedCount }}</el-descriptions-item>
            <el-descriptions-item label="场地容量">{{ seatMap.capacity }}</el-descriptions-item>
          </el-descriptions>

          <el-alert
            type="info"
            :closable="false"
            show-icon
            style="margin-top: 12px"
            title="选座只锁定座位，不影响报名状态；取消选座后座位会释放给其他同学。"
          />
        </el-card>
      </el-col>
    </el-row>

    <el-empty v-else description="这场讲座还没有安排场地" />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { MagicStick, Refresh, RefreshLeft } from '@element-plus/icons-vue'
import EmptyState from '@/components/EmptyState.vue'
import { getMyRegistrations } from '@/api/registration'
import { claimSeat, getSeatMap, randomSeat, releaseSeat } from '@/api/seat'

/**
 * 学生选座页。
 *
 * 三处刻意的设计：
 * 1. 只列"我的报名"，不让学生从全站讲座里挑 —— 没报名的人选座是无效操作；
 * 2. 座位按钮禁用态直接透传后端算好的 state，前端不重复判断"这座位能不能点"；
 * 3. 每次操作后整张座位图整体替换（后端返回最新图），避免本地增量更新出错。
 */
const myLectures = ref([])
const listLoading = ref(false)
const lectureId = ref(null)
const seatMap = ref(null)
const loading = ref(false)
const acting = ref(false)

const gridStyle = computed(() => {
  const cols = seatMap.value?.cols || 10
  return { gridTemplateColumns: `repeat(${cols}, minmax(0, 1fr))` }
})

async function loadMyLectures() {
  listLoading.value = true
  try {
    const page = await getMyRegistrations({ pageNum: 1, pageSize: 50 })
    // 只保留占住名额的报名（候补、已取消不能选座）
    const allowed = ['REGISTERED', 'CHECKED_IN', 'ATTENDED', 'EVALUATED']
    myLectures.value = (page.records || []).filter((item) => allowed.includes(item.status))
    if (myLectures.value.length && !lectureId.value) {
      lectureId.value = myLectures.value[0].lectureId
      await loadSeatMap()
    }
  } finally {
    listLoading.value = false
  }
}

async function loadSeatMap() {
  if (!lectureId.value) return
  loading.value = true
  seatMap.value = null
  try {
    seatMap.value = await getSeatMap(lectureId.value)
  } catch {
    seatMap.value = null
  } finally {
    loading.value = false
  }
}

async function doClaim(seatNo) {
  acting.value = true
  try {
    seatMap.value = await claimSeat(lectureId.value, seatNo)
    ElMessage.success(`已选 ${seatNo}`)
  } finally {
    acting.value = false
  }
}

async function doRandom() {
  acting.value = true
  try {
    seatMap.value = await randomSeat(lectureId.value)
    ElMessage.success(`系统给你分配了 ${seatMap.value.mySeatNo}`)
  } finally {
    acting.value = false
  }
}

async function doRelease() {
  acting.value = true
  try {
    seatMap.value = await releaseSeat(lectureId.value)
    ElMessage.success('已取消选座')
  } finally {
    acting.value = false
  }
}

onMounted(loadMyLectures)
</script>

<style scoped>
.picker-bar {
  margin-bottom: 16px;
}

.picker-bar :deep(.el-form-item) {
  margin-bottom: 0;
}

.hall-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 14px;
}

.hall-name {
  font-size: 16px;
  font-weight: 600;
}

.stage {
  margin: 0 auto 16px;
  width: 55%;
  text-align: center;
  font-size: 12px;
  letter-spacing: 6px;
  color: var(--el-text-color-secondary);
  background: linear-gradient(180deg, var(--el-fill-color), transparent);
  border-radius: 8px;
  padding: 8px 0;
}

.seat-grid {
  display: grid;
  gap: 5px;
  padding: 4px;
}

.seat {
  aspect-ratio: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  border-radius: 6px;
  border: 1px solid var(--el-color-primary-light-7);
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  cursor: not-allowed;
  transition: transform 0.12s, box-shadow 0.12s;
  padding: 0;
}

.seat--clickable {
  cursor: pointer;
}

.seat--clickable:hover {
  transform: translateY(-2px);
  box-shadow: 0 4px 10px rgba(47, 134, 255, 0.25);
  background: var(--el-color-primary-light-8);
}

.seat--occupied {
  background: #f2f3f5;
  color: #b1b3b8;
  border-color: #e4e7ed;
}

.seat--mine {
  background: var(--el-color-primary);
  color: #fff;
  border-color: var(--el-color-primary);
  box-shadow: 0 0 0 3px var(--el-color-primary-light-7);
}

.seat--disabled {
  background: repeating-linear-gradient(45deg, #f5f7fa, #f5f7fa 3px, #e9ecf1 3px, #e9ecf1 6px);
  color: #c0c4cc;
  border-color: #e4e7ed;
}

.legend {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
  margin-top: 16px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.dot {
  display: inline-block;
  width: 10px;
  height: 10px;
  border-radius: 3px;
  margin-right: 4px;
  vertical-align: middle;
}

.dot--available {
  background: var(--el-color-primary-light-7);
}

.dot--mine {
  background: var(--el-color-primary);
}

.dot--occupied {
  background: #dcdfe6;
}

.dot--disabled {
  background: #e9ecf1;
}

.my-seat {
  text-align: center;
  padding: 8px 0;
}

.my-seat-no {
  font-size: 40px;
  font-weight: 700;
  color: var(--el-color-primary);
  line-height: 1.2;
  margin-bottom: 6px;
}

.my-seat-position {
  font-size: 15px;
  font-weight: 500;
  margin-bottom: 8px;
  color: var(--el-text-color-primary);
}
</style>
