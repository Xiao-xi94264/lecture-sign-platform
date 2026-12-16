<template>
  <div class="page-container">
    <div class="page-header">
      <div>
        <h3 class="page-title">场地管理</h3>
        <p class="text-muted" style="margin: 0">
          按容量挑一间装得下听众的教室 / 讲堂；选定后学生就能在座位图上选座。
        </p>
      </div>
      <el-button v-if="canManage" type="primary" :icon="Plus" @click="openCreate">新增场地</el-button>
    </div>

    <!-- 筛选：容量区间是核心，主办方最常见的诉求就是"要装得下 80 人" -->
    <el-card shadow="never" class="filter-card">
      <el-form :inline="true" :model="query" @submit.prevent>
        <el-form-item label="关键字">
          <el-input v-model="query.keyword" placeholder="名称 / 楼栋 / 房间号" clearable style="width: 180px" @keyup.enter="load" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="query.type" placeholder="全部" clearable style="width: 120px">
            <el-option label="教室" :value="1" />
            <el-option label="讲堂" :value="2" />
            <el-option label="报告厅" :value="3" />
          </el-select>
        </el-form-item>
        <el-form-item label="容量">
          <el-input-number v-model="query.minCapacity" :min="0" :max="2000" :step="20" controls-position="right" style="width: 110px" />
          <span style="margin: 0 6px">~</span>
          <el-input-number v-model="query.maxCapacity" :min="0" :max="2000" :step="20" controls-position="right" style="width: 110px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :icon="Search" @click="load">筛选</el-button>
          <el-button :icon="Refresh" @click="reset">重置</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <EmptyState v-if="loading" type="loading" />
    <EmptyState v-else-if="!venues.length" type="empty" description="没有符合条件的场地，放宽容量区间试试" />

    <el-row v-else :gutter="16" style="margin-top: 16px">
      <el-col v-for="venue in pagedVenues" :key="venue.id" :xs="24" :sm="12" :lg="8" style="margin-bottom: 16px">
        <el-card shadow="hover" class="venue-card">
          <div class="venue-head">
            <div>
              <div class="venue-name">{{ venue.name }}</div>
              <div class="text-muted" style="font-size: 12px">
                {{ venue.building }} · {{ venue.floor }} 层 · {{ venue.roomNo }}
              </div>
              <!-- 位置描述：一句话说清怎么走，学生第一次来也能找到 -->
              <div v-if="venue.locationDesc" class="venue-location">
                <el-icon><Guide /></el-icon>
                {{ venue.locationDesc }}
              </div>
            </div>
            <el-tag :type="typeTag(venue.type)" effect="plain" size="small">{{ venue.typeName }}</el-tag>
          </div>

          <div class="venue-metrics">
            <div class="metric">
              <span class="metric-value">{{ venue.capacity }}</span>
              <span class="metric-label">容量（人）</span>
            </div>
            <div class="metric">
              <span class="metric-value">{{ venue.gridRows }}×{{ venue.gridCols }}</span>
              <span class="metric-label">座位图</span>
            </div>
            <div class="metric">
              <span class="metric-value">{{ venue.lectureCount || 0 }}</span>
              <span class="metric-label">已排讲座</span>
            </div>
          </div>

          <p class="facilities">
            <el-icon><Location /></el-icon>
            {{ venue.facilities || '未登记设施' }}
          </p>

          <div class="venue-actions">
            <el-button size="small" :icon="Grid" @click="previewSeats(venue)">看座位图</el-button>
            <el-button v-if="canManage" size="small" type="primary" plain @click="openBind(venue)">
              安排讲座
            </el-button>
            <el-button v-if="canManage" size="small" text @click="openEdit(venue)">编辑</el-button>
            <el-button v-if="isAdmin" size="small" text type="danger" @click="removeVenue(venue)">删除</el-button>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 25 个场地一屏放不下，也不该一次全铺：按页看，需要再翻 -->
    <div v-if="venues.length > pageSize" class="venue-pager">
      <el-pagination
        v-model:current-page="pageNum"
        :page-size="pageSize"
        :total="venues.length"
        layout="prev, pager, next, total"
        background
      />
    </div>

    <!-- ============ 新增 / 编辑 ============ -->
    <el-dialog v-model="formVisible" :title="form.id ? '编辑场地' : '新增场地'" width="560px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="场地名称" prop="name">
          <el-input v-model="form.name" placeholder="如：明德楼 A301" maxlength="80" />
        </el-form-item>
        <el-form-item label="楼栋" prop="building">
          <el-input v-model="form.building" placeholder="如：明德楼" maxlength="50" />
        </el-form-item>
        <el-form-item label="楼层" prop="floor">
          <el-input-number v-model="form.floor" :min="-3" :max="120" controls-position="right" />
          <span class="text-muted" style="margin-left: 8px">层</span>
        </el-form-item>
        <el-form-item label="房间号" prop="roomNo">
          <el-input v-model="form.roomNo" placeholder="如：A301" maxlength="20" />
        </el-form-item>
        <el-form-item label="位置描述">
          <el-input
            v-model="form.locationDesc"
            placeholder="怎么走：如「A 座 3 层东侧，电梯口右转第 2 间」"
            maxlength="200"
            show-word-limit
          />
        </el-form-item>
        <el-form-item label="类型" prop="type">
          <el-radio-group v-model="form.type">
            <el-radio :value="1">教室</el-radio>
            <el-radio :value="2">讲堂</el-radio>
            <el-radio :value="3">报告厅</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="容纳人数" prop="capacity">
          <el-input-number v-model="form.capacity" :min="1" :max="2000" :step="10" controls-position="right" />
          <span class="text-muted" style="margin-left: 8px">座位图会按容量自动铺，可手动调整行列</span>
        </el-form-item>
        <el-form-item label="座位行列">
          <el-input-number v-model="form.gridRows" :min="1" :max="60" controls-position="right" style="width: 110px" />
          <span style="margin: 0 6px">行 ×</span>
          <el-input-number v-model="form.gridCols" :min="1" :max="60" controls-position="right" style="width: 110px" />
          <span style="margin-left: 6px">列</span>
        </el-form-item>
        <el-form-item label="设施">
          <el-input v-model="form.facilities" type="textarea" :rows="2" placeholder="投影,音响,话筒" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="formVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitForm">保存</el-button>
      </template>
    </el-dialog>

    <!-- ============ 座位图预览 ============ -->
    <el-dialog v-model="seatVisible" :title="seatTitle" width="720px">
      <EmptyState v-if="seatLoading" type="loading" />
      <template v-else-if="seatMap">
        <div class="stage">讲台 / 屏幕</div>
        <div class="seat-grid" :style="gridStyle">
          <div
            v-for="seat in seatMap.seats"
            :key="seat.seatNo"
            class="seat"
            :class="'seat--' + seat.state.toLowerCase()"
            :title="seat.seatNo + '（' + seat.zone + '）'"
          >
            {{ seat.colNo }}
          </div>
        </div>
        <div class="legend">
          <span><i class="dot dot--available" />可选 {{ seatMap.availableCount }}</span>
          <span><i class="dot dot--occupied" />已占 {{ seatMap.occupiedCount }}</span>
          <span><i class="dot dot--disabled" />停用</span>
        </div>
      </template>
    </el-dialog>

    <!-- ============ 给讲座安排场地 ============ -->
    <el-dialog v-model="bindVisible" :title="'安排讲座到 ' + (bindingVenue?.name || '')" width="560px">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
        :title="'该场地容量 ' + (bindingVenue?.capacity || 0) + ' 人，讲座名额超过这个数会被拒绝'" />
      <el-form label-width="90px">
        <el-form-item label="选择讲座">
          <el-select v-model="bindLectureId" filterable placeholder="选一场讲座" style="width: 100%">
            <el-option
              v-for="lec in lectures"
              :key="lec.id"
              :label="lec.title + '（名额 ' + (lec.capacity || '不限') + '）'"
              :value="lec.id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="bindVisible = false">取消</el-button>
        <el-button type="primary" :loading="binding" @click="submitBind">确认安排</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Grid, Guide, Location, Plus, Refresh, Search } from '@element-plus/icons-vue'
import EmptyState from '@/components/EmptyState.vue'
import { useUserStore } from '@/stores/user'
import {
  bindLectureVenue,
  createVenue,
  deleteVenue,
  getVenueSeats,
  listVenues,
  updateVenue
} from '@/api/venue'
import { getLectureList } from '@/api/lecture'

/**
 * 场地管理页（主办方 / 管理员）。
 *
 * 设计意图：主办方发讲座前最关心的是"这间装得下吗、还有多少座位"，
 * 所以卡片上直接把容量、座位图尺寸、已排讲座数三个数字摆在最前面，
 * 而不是塞进详情弹窗里。
 */
const userStore = useUserStore()
const isAdmin = computed(() => Number(userStore.roleCode) === 3)
const canManage = computed(() => [2, 3].includes(Number(userStore.roleCode)))

const venues = ref([])
const loading = ref(false)
const query = reactive({ keyword: '', type: null, minCapacity: null, maxCapacity: null })

// 场地扩到 25 个之后一屏放不下，也不该一次全渲染：一页 9 个，翻页看
const pageNum = ref(1)
const pageSize = 9
const pagedVenues = computed(() => {
  const start = (pageNum.value - 1) * pageSize
  return venues.value.slice(start, start + pageSize)
})

async function load() {
  loading.value = true
  try {
    const params = {}
    if (query.keyword) params.keyword = query.keyword
    if (query.type) params.type = query.type
    if (query.minCapacity) params.minCapacity = query.minCapacity
    if (query.maxCapacity) params.maxCapacity = query.maxCapacity
    venues.value = await listVenues(params)
    pageNum.value = 1
  } finally {
    loading.value = false
  }
}

function reset() {
  query.keyword = ''
  query.type = null
  query.minCapacity = null
  query.maxCapacity = null
  load()
}

function typeTag(type) {
  return type === 3 ? 'warning' : type === 2 ? 'success' : 'info'
}

// ---------------- 新增 / 编辑 ----------------
const formVisible = ref(false)
const saving = ref(false)
const formRef = ref(null)
const emptyForm = () => ({
  id: null,
  name: '',
  building: '',
  floor: 1,
  roomNo: '',
  locationDesc: '',
  type: 1,
  capacity: 60,
  gridRows: 6,
  gridCols: 10,
  facilities: ''
})
const form = reactive(emptyForm())

const rules = {
  name: [{ required: true, message: '请输入场地名称', trigger: 'blur' }],
  building: [{ required: true, message: '请输入楼栋', trigger: 'blur' }],
  floor: [{ required: true, message: '请输入楼层', trigger: 'change' }],
  roomNo: [{ required: true, message: '请输入房间号', trigger: 'blur' }],
  type: [{ required: true, message: '请选择类型', trigger: 'change' }],
  capacity: [{ required: true, message: '请输入容纳人数', trigger: 'change' }]
}

function openCreate() {
  Object.assign(form, emptyForm())
  formVisible.value = true
}

function openEdit(venue) {
  Object.assign(form, {
    id: venue.id,
    name: venue.name,
    building: venue.building,
    floor: venue.floor,
    roomNo: venue.roomNo,
    locationDesc: venue.locationDesc || '',
    type: venue.type,
    capacity: venue.capacity,
    gridRows: venue.gridRows,
    gridCols: venue.gridCols,
    facilities: venue.facilities || ''
  })
  formVisible.value = true
}

async function submitForm() {
  if (!formRef.value) return
  await formRef.value.validate(async (valid) => {
    if (!valid) return
    saving.value = true
    try {
      const payload = { ...form }
      delete payload.id
      if (form.id) {
        await updateVenue(form.id, payload)
        ElMessage.success('已保存')
      } else {
        await createVenue(payload)
        ElMessage.success('场地已创建，座位图已生成')
      }
      formVisible.value = false
      load()
    } finally {
      saving.value = false
    }
  })
}

async function removeVenue(venue) {
  try {
    await ElMessageBox.confirm(
      `确定删除「${venue.name}」吗？仍被讲座使用时会拒绝删除。`,
      '删除场地',
      { type: 'warning' }
    )
  } catch {
    return
  }
  await deleteVenue(venue.id)
  ElMessage.success('已删除')
  load()
}

// ---------------- 座位图预览 ----------------
const seatVisible = ref(false)
const seatLoading = ref(false)
const seatMap = ref(null)
const seatTitle = ref('座位图')

const gridStyle = computed(() => {
  const cols = seatMap.value?.cols || 10
  return { gridTemplateColumns: `repeat(${cols}, minmax(0, 1fr))` }
})

async function previewSeats(venue) {
  seatTitle.value = `${venue.name} · 座位图`
  seatVisible.value = true
  seatLoading.value = true
  seatMap.value = null
  try {
    seatMap.value = await getVenueSeats(venue.id)
  } finally {
    seatLoading.value = false
  }
}

// ---------------- 安排讲座 ----------------
const bindVisible = ref(false)
const binding = ref(false)
const bindingVenue = ref(null)
const bindLectureId = ref(null)
const lectures = ref([])

async function openBind(venue) {
  bindingVenue.value = venue
  bindLectureId.value = null
  bindVisible.value = true
  if (!lectures.value.length) {
    const page = await getLectureList({ pageNum: 1, pageSize: 50 })
    lectures.value = page.records || []
  }
}

async function submitBind() {
  if (!bindLectureId.value) {
    ElMessage.warning('请先选择一场讲座')
    return
  }
  binding.value = true
  try {
    await bindLectureVenue(bindLectureId.value, bindingVenue.value.id)
    ElMessage.success('场地已安排，学生现在可以选座了')
    bindVisible.value = false
    load()
  } finally {
    binding.value = false
  }
}

onMounted(load)
</script>

<style scoped>
.filter-card {
  margin-bottom: 8px;
}

.filter-card :deep(.el-form-item) {
  margin-bottom: 8px;
}

.venue-card {
  height: 100%;
  display: flex;
  flex-direction: column;
}

.venue-head {
  display: flex;
  justify-content: space-between;
  align-items: flex-start;
  gap: 8px;
}

.venue-name {
  font-size: 16px;
  font-weight: 600;
  margin-bottom: 2px;
}

/* 位置描述：弱化但不能太浅，学生第一次找场地全靠这行字 */
.venue-location {
  display: flex;
  align-items: flex-start;
  gap: 4px;
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-color-primary);
  opacity: 0.85;
}

.venue-pager {
  display: flex;
  justify-content: center;
  margin-top: 4px;
}

.venue-metrics {
  display: flex;
  gap: 8px;
  margin: 14px 0 10px;
}

.metric {
  flex: 1;
  background: var(--el-fill-color-light);
  border-radius: 8px;
  padding: 8px 10px;
  text-align: center;
}

.metric-value {
  display: block;
  font-size: 18px;
  font-weight: 600;
  color: var(--el-color-primary);
  line-height: 1.2;
}

.metric-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.facilities {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin: 0 0 12px;
  min-height: 18px;
}

.venue-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: auto;
}

/* ---------- 座位网格（与选座页保持同一套视觉语言） ---------- */
.stage {
  margin: 0 auto 14px;
  width: 60%;
  text-align: center;
  font-size: 12px;
  letter-spacing: 4px;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color);
  border-radius: 6px;
  padding: 6px 0;
}

.seat-grid {
  display: grid;
  gap: 4px;
}

.seat {
  aspect-ratio: 1;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 11px;
  border-radius: 4px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  border: 1px solid var(--el-color-primary-light-7);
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
}

.seat--disabled {
  background: repeating-linear-gradient(45deg, #f5f7fa, #f5f7fa 3px, #e9ecf1 3px, #e9ecf1 6px);
  color: #c0c4cc;
  border-color: #e4e7ed;
}

.legend {
  display: flex;
  gap: 16px;
  margin-top: 14px;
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

.dot--occupied {
  background: #dcdfe6;
}

.dot--disabled {
  background: #e9ecf1;
}
</style>
