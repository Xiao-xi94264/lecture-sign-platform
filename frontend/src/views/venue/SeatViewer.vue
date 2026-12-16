<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h3 class="page-title">座位查看</h3>
        <p class="text-muted" style="margin: 0">
          管理员只读视图：看每个场地怎么排座、哪些座位已被选、哪些停用。管理员不参与选座。
        </p>
      </div>
    </div>

    <el-card shadow="never" class="filter-card">
      <el-form :inline="true" @submit.prevent>
        <el-form-item label="场地">
          <el-select v-model="venueId" filterable placeholder="选择场地" style="width: 300px" @change="load">
            <el-option
              v-for="venue in venues"
              :key="venue.id"
              :label="`${venue.name}（${venue.typeName} · ${venue.capacity} 人 · ${venue.statusName}）`"
              :value="venue.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="讲座 ID">
          <el-input
            v-model="lectureIdInput"
            placeholder="可选：填了就看这场讲座的占座"
            clearable
            style="width: 220px"
            @keyup.enter="load"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="load">查看座位图</el-button>
          <el-button :icon="Refresh" @click="load">刷新</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <EmptyState v-if="loading" type="loading" />
    <EmptyState v-else-if="!venueId" type="empty" description="先选择一个场地" />

    <el-row v-else-if="seatMap" :gutter="16">
      <el-col :xs="24" :lg="18">
        <el-card shadow="never">
          <template #header>
            <div class="head">
              <span class="card-title">{{ seatMap.venueName }} · 座位图</span>
              <span class="text-muted" style="font-size: 12px">
                {{ seatMap.rows }} 行 × {{ seatMap.cols }} 列 · 容量 {{ seatMap.capacity }} 人
              </span>
            </div>
          </template>
          <SeatMapBoard :seat-map="seatMap" />
        </el-card>
      </el-col>

      <el-col :xs="24" :lg="6">
        <el-card shadow="never">
          <template #header><span class="card-title">座位占用</span></template>
          <el-descriptions :column="1" size="small">
            <el-descriptions-item label="可选">{{ seatMap.availableCount }}</el-descriptions-item>
            <el-descriptions-item label="已被选">{{ seatMap.occupiedCount }}</el-descriptions-item>
            <el-descriptions-item label="场地容量">{{ seatMap.capacity }}</el-descriptions-item>
          </el-descriptions>
          <el-alert
            type="info"
            :closable="false"
            show-icon
            style="margin-top: 12px"
            title="灰色座位是已被同学选走的，其他同学选座时直接不可点。管理员账号没有报名单，因此只读。"
          />
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { Refresh, Search } from '@element-plus/icons-vue'
import EmptyState from '@/components/EmptyState.vue'
import SeatMapBoard from '@/components/SeatMapBoard.vue'
import { getVenueSeats, listVenues } from '@/api/venue'

const venues = ref([])
const venueId = ref(null)
const lectureIdInput = ref('')
const seatMap = ref(null)
const loading = ref(false)

async function load() {
  if (!venueId.value) return
  loading.value = true
  try {
    const lectureId = lectureIdInput.value ? Number(lectureIdInput.value) : undefined
    seatMap.value = await getVenueSeats(venueId.value, lectureId || undefined)
  } catch {
    seatMap.value = null
  } finally {
    loading.value = false
  }
}

async function init() {
  venues.value = await listVenues({})
  if (venues.value.length) {
    venueId.value = venues.value[0].id
    await load()
  }
}

onMounted(init)
</script>

<style scoped>
.filter-card {
  margin-bottom: 16px;
}

.filter-card :deep(.el-form-item) {
  margin-bottom: 8px;
}

.head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-title {
  font-size: 14px;
  font-weight: 500;
}
</style>