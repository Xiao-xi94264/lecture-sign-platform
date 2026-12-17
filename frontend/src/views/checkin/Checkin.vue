<template>
  <div class="checkin-page">
    <!-- ==================== 学生：自助签到 ==================== -->
    <el-card v-if="isStudent" shadow="never" class="section">
      <template #header>
        <div class="card-header">
          <span class="card-title">自助签到</span>
          <el-button text :icon="Refresh" @click="loadMyRegistrations">刷新</el-button>
        </div>
      </template>

      <EmptyState v-if="myRegLoading" type="loading" />
      <EmptyState v-else-if="myRegError" type="error" description="我的报名加载失败">
        <el-button size="small" @click="loadMyRegistrations">重试</el-button>
      </EmptyState>
      <EmptyState v-else-if="!checkinable.length" type="empty" description="你还没有「已报名」且待签到的讲座">
        <el-button size="small" type="primary" @click="router.push('/lectures')">去找讲座</el-button>
      </EmptyState>

      <template v-else>
        <el-form inline @submit.prevent>
          <el-form-item label="讲座">
            <el-select
              v-model="selfForm.registrationId"
              filterable
              placeholder="选择要签到的讲座"
              style="width: 360px"
            >
              <el-option
                v-for="r in checkinable"
                :key="r.id"
                :label="r.lectureTitle || `讲座 #${r.lectureId}`"
                :value="String(r.id)"
              >
                <span class="opt-main">{{ r.lectureTitle || `讲座 #${r.lectureId}` }}</span>
                <span class="opt-meta">{{ formatTime(r.lectureStartTime) }}</span>
              </el-option>
            </el-select>
          </el-form-item>
          <el-form-item label="签到码">
            <el-input
              v-model="selfForm.checkinCode"
              placeholder="现场投屏的 8 位签到码"
              clearable
              style="width: 240px"
            />
          </el-form-item>
          <el-form-item>
            <el-button type="primary" :loading="selfSubmitting" @click="onSelfCheckin">提交签到</el-button>
          </el-form-item>
        </el-form>
        <p class="sub tip">签到码由主办方在讲座详情页或签到核销页给出；提交成功后报名状态变为「已签到」。</p>
      </template>
    </el-card>

    <!-- ==================== 主办方 / 管理员：选讲座 ==================== -->
    <el-card v-if="canManage" shadow="never" class="section">
      <template #header>
        <div class="card-header">
          <span class="card-title">第 1 步 · 选择讲座</span>
          <el-button text :icon="Refresh" :loading="lectureLoading" @click="loadLectures('')">刷新</el-button>
        </div>
      </template>

      <div class="picker-row">
        <el-select
          v-model="selectedLectureId"
          filterable
          remote
          remote-show-suffix
          :remote-method="searchLectures"
          :loading="lectureLoading"
          placeholder="输入标题搜索，或从列表里选一场"
          style="width: 440px"
          @change="onLectureChange"
        >
          <el-option
            v-for="l in lectures"
            :key="l.id"
            :label="l.title"
            :value="String(l.id)"
          >
            <span class="opt-main">{{ l.title }}</span>
            <span class="opt-meta">
              {{ lectureStatusOf(l.status).label }} · {{ formatTime(l.startTime) }}
            </span>
          </el-option>
        </el-select>
        <span class="sub">
          {{ isAdmin ? '管理员可选全站讲座' : '只列出你名下的讲座' }}；选完直接出名单，不需要手填任何 ID
        </span>
      </div>
    </el-card>

    <!-- ==================== 主办方 / 管理员：报名名单（核销 / 听讲 / 未签到） ==================== -->
    <el-card v-if="canManage && selectedLectureId" shadow="never" class="section">
      <template #header>
        <div class="card-header">
          <div class="head-left">
            <span class="card-title">第 2 步 · 报名名单</span>
            <StatusTag v-if="selectedLecture" :status="selectedLecture.status" kind="lecture" />
            <span class="lecture-title">{{ selectedLecture?.title || '' }}</span>
          </div>
          <div class="head-right">
            <span v-if="selectedLecture?.signCode" class="sign-code-box">
              签到码 <b>{{ selectedLecture.signCode }}</b>
              <el-button link type="primary" @click="copySignCode">复制</el-button>
            </span>
            <el-button text :icon="Refresh" :loading="rosterLoading" @click="refreshAfterAction">刷新</el-button>
          </div>
        </div>
      </template>

      <div class="summary">
        <div class="summary-item">
          <span class="summary-label">有效报名</span>
          <b class="summary-value">{{ stats.registrationCount ?? '-' }}</b>
        </div>
        <div class="summary-item">
          <span class="summary-label">已签到</span>
          <b class="summary-value is-ok">{{ stats.checkinCount ?? '-' }}</b>
        </div>
        <div class="summary-item">
          <span class="summary-label">到场率</span>
          <b class="summary-value is-warn">{{ stats.attendanceRate ?? '-' }}%</b>
        </div>
        <div class="summary-item">
          <span class="summary-label">已评价</span>
          <b class="summary-value">{{ stats.feedbackCount ?? '-' }}</b>
        </div>
      </div>

      <div class="toolbar">
        <el-select
          v-model="roster.status"
          placeholder="全部状态"
          clearable
          style="width: 180px"
          @change="onRosterFilterChange"
        >
          <el-option v-for="opt in STATUS_OPTIONS" :key="opt.value" :label="opt.label" :value="opt.value" />
        </el-select>
        <el-button
          type="primary"
          :disabled="!selectedRows.length"
          :loading="batchChecking"
          @click="onBatchCheckin"
        >
          批量核销{{ selectedRows.length ? `（${selectedRows.length}）` : '' }}
        </el-button>
        <span class="sub">勾选状态为「已报名」的学生后批量核销；每行也可以单独操作</span>
      </div>

      <EmptyState v-if="rosterLoading" type="loading" />
      <EmptyState v-else-if="rosterError" type="error" description="报名名单加载失败">
        <el-button size="small" @click="loadRoster">重试</el-button>
      </EmptyState>
      <EmptyState v-else-if="!rosterRows.length" type="empty" description="该状态下没有报名记录" />

      <template v-else>
        <el-table
          :data="rosterRows"
          border
          stripe
          row-key="id"
          @selection-change="onSelectionChange"
        >
          <el-table-column type="selection" width="48" :selectable="isCheckinable" />
          <el-table-column label="学生" min-width="140">
            <template #default="{ row }">{{ row.userName || `用户 #${row.userId}` }}</template>
          </el-table-column>
          <el-table-column label="状态" width="110">
            <template #default="{ row }">
              <StatusTag :status="row.status" kind="registration" :effect="'light'" />
            </template>
          </el-table-column>
          <el-table-column label="报名时间" width="160">
            <template #default="{ row }">{{ formatTime(row.appliedAt) }}</template>
          </el-table-column>
          <el-table-column label="候补队号" width="100" align="center">
            <template #default="{ row }">{{ row.queueNo ?? '—' }}</template>
          </el-table-column>
          <el-table-column label="操作" width="280" fixed="right">
            <template #default="{ row }">
              <el-button
                v-if="row.status === 'REGISTERED'"
                link
                type="primary"
                :loading="actingId === row.id"
                @click="onSingleCheckin(row)"
              >
                核销签到
              </el-button>
              <el-button
                v-if="row.status === 'CHECKED_IN'"
                link
                type="success"
                :loading="actingId === row.id"
                @click="onMarkAttended(row)"
              >
                标记听讲
              </el-button>
              <el-button
                v-if="row.status === 'WAITLISTED'"
                link
                type="warning"
                :loading="actingId === row.id"
                @click="onPromote(row)"
              >
                候补转正
              </el-button>
              <el-button
                v-if="row.status === 'REGISTERED' && lectureStarted"
                link
                type="danger"
                :loading="actingId === row.id"
                @click="onMarkNoShow(row)"
              >
                未签到取消
              </el-button>
              <el-button link @click="goDetail(row)">详情</el-button>
            </template>
          </el-table-column>
        </el-table>

        <el-pagination
          class="pager"
          layout="total, prev, pager, next"
          :total="rosterTotal"
          :current-page="roster.page"
          :page-size="roster.pageSize"
          @current-change="onRosterPageChange"
        />
      </template>
    </el-card>

    <!-- ==================== 主办方 / 管理员：本场签到流水 ==================== -->
    <el-card v-if="canManage && selectedLectureId" shadow="never" class="section">
      <template #header>
        <div class="card-header">
          <span class="card-title">第 3 步 · 本场签到流水</span>
          <el-button text :icon="Refresh" @click="loadCheckinRecords">刷新</el-button>
        </div>
      </template>

      <EmptyState v-if="recordLoading" type="loading" />
      <EmptyState v-else-if="recordError" type="error" description="签到流水加载失败">
        <el-button size="small" @click="loadCheckinRecords">重试</el-button>
      </EmptyState>
      <EmptyState v-else-if="!recordRows.length" type="empty" description="本场还没有签到记录" />

      <template v-else>
        <el-table :data="recordRows" border stripe>
          <el-table-column prop="registrationId" label="报名记录" width="120" />
          <el-table-column prop="userName" label="学生" min-width="120" />
          <el-table-column label="签到时间" width="170">
            <template #default="{ row }">{{ formatTime(row.checkinTime) }}</template>
          </el-table-column>
          <el-table-column label="签到方式" width="110">
            <template #default="{ row }">{{ methodText(row.checkinMethod) }}</template>
          </el-table-column>
          <el-table-column label="核销人" width="120">
            <template #default="{ row }">{{ row.operatorId ?? '—' }}</template>
          </el-table-column>
        </el-table>

        <el-pagination
          class="pager"
          layout="total, prev, pager, next"
          :total="recordTotal"
          :current-page="recordsQuery.page"
          :page-size="recordsQuery.pageSize"
          @current-change="onRecordPageChange"
        />
      </template>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { checkinBatch, checkinCreate, checkinPage, markAttended } from '@/api/checkin'
import { getLectureDetail, getLectureList, lectureStatusOf } from '@/api/lecture'
import { getLectureStats } from '@/api/stats'
import {
  getLectureRegistrations,
  getMyRegistrations,
  markNoShow,
  promoteRegistration
} from '@/api/registration'
import EmptyState from '@/components/EmptyState.vue'
import StatusTag from '@/components/StatusTag.vue'

/**
 * 签到核销页（owner: lqk，2026-12-17 改造）。
 *
 * <p><b>为什么改：</b>旧版主办方端是"手填讲座 ID + 手填报名记录 ID（逗号分隔）"，
 * 演示时得先去别处抄一串雪花 ID，主流程（签到 / 听讲）根本走不顺。
 * 现在改成三步式、全部靠点选：</p>
 * <ol>
 *   <li>选讲座：下拉里直接是"我名下的讲座"（主办方后端强制 own，管理员看全站），支持标题远程搜索；</li>
 *   <li>报名名单：拉该讲座的报名记录并分页展示，每行按状态给出可用动作——
 *       <b>核销签到</b>（REGISTERED）、<b>标记听讲</b>（CHECKED_IN）、
 *       <b>候补转正</b>（WAITLISTED）、<b>未签到取消</b>（REGISTERED 且讲座已开始）；
 *       勾选多条「已报名」可批量核销；</li>
 *   <li>签到流水：本场的签到记录（时间、方式、核销人）。</li>
 * </ol>
 *
 * <p><b>状态机约束（必须和后端一致，否则按钮点了必报错）：</b>
 * 核销只接受 REGISTERED；听讲只接受 CHECKED_IN（后端 20001 / 提示"尚未签到"）；
 * 未签到取消只接受 REGISTERED 且讲座已开始（后端 20009）；候补转正只接受 WAITLISTED。
 * 所以这里用 v-if 精确控制按钮，而不是"给了再说"。</p>
 */
const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const roleCode = computed(() => Number(userStore.roleCode))
const isStudent = computed(() => roleCode.value === 1)
const canManage = computed(() => roleCode.value === 2 || roleCode.value === 3)
const isAdmin = computed(() => roleCode.value === 3)

const formatTime = (value) => (value ? String(value).replace('T', ' ').slice(0, 16) : '—')

/* ==================== 学生：自助签到 ==================== */
const myRegs = ref([])
const myRegLoading = ref(false)
const myRegError = ref(false)
const checkinable = computed(() => myRegs.value.filter((r) => r.status === 'REGISTERED'))

const selfForm = reactive({ registrationId: '', checkinCode: '' })
const selfSubmitting = ref(false)

async function loadMyRegistrations() {
  if (!isStudent.value) return
  myRegLoading.value = true
  myRegError.value = false
  try {
    const data = await getMyRegistrations({ page: 1, pageSize: 100, status: 'REGISTERED' })
    myRegs.value = data?.records || []
    // 刚签完到的那条状态会变成 CHECKED_IN，下拉里没有它了，顺手清空选中避免展示一个已失效的 ID
    if (
      selfForm.registrationId &&
      !myRegs.value.some((r) => String(r.id) === selfForm.registrationId)
    ) {
      selfForm.registrationId = ''
    }
  } catch {
    myRegError.value = true
    myRegs.value = []
  } finally {
    myRegLoading.value = false
  }
}

async function onSelfCheckin() {
  if (!selfForm.registrationId || !selfForm.checkinCode.trim()) {
    ElMessage.warning('请先选择讲座并填写签到码')
    return
  }
  const reg = checkinable.value.find((r) => String(r.id) === selfForm.registrationId)
  if (!reg) {
    ElMessage.warning('该讲座不在可签到状态，请刷新后重试')
    return
  }
  selfSubmitting.value = true
  try {
    await checkinCreate({ lectureId: reg.lectureId, checkinCode: selfForm.checkinCode.trim() })
    ElMessage.success('签到成功')
    selfForm.checkinCode = ''
    selfForm.registrationId = ''
    await loadMyRegistrations()
  } catch {
    // 拦截器统一提示（签到码无效 / 已签到 / 不在时间窗 等）
  } finally {
    selfSubmitting.value = false
  }
}

/* ==================== 主办方 / 管理员：选讲座 ==================== */
const lectures = ref([])
const lectureLoading = ref(false)
const selectedLectureId = ref('')
const selectedLecture = computed(
  () => lectures.value.find((l) => String(l.id) === selectedLectureId.value) || null
)

/** 讲师是否已开始——决定「未签到取消」是否出现（后端要求讲座已开始，否则 20009） */
const lectureStarted = computed(() => {
  const t = selectedLecture.value?.startTime
  if (!t) return false
  const ts = new Date(String(t).replace(' ', 'T')).getTime()
  return !Number.isNaN(ts) && ts <= Date.now()
})

async function loadLectures(keyword = '') {
  lectureLoading.value = true
  try {
    const data = await getLectureList({
      keyword: keyword || undefined,
      page: 1,
      pageSize: 50
    })
    const rows = data?.records || []
    // 远程搜索换了关键字后，已选中的那场可能不在结果里；把它留在最前面，
    // 否则 el-select 只显示一串 ID，看起来像"选择丢了"
    const sel = selectedLecture.value
    lectures.value = sel && !rows.some((l) => String(l.id) === String(sel.id)) ? [sel, ...rows] : rows
  } catch {
    lectures.value = selectedLecture.value ? [selectedLecture.value] : []
  } finally {
    lectureLoading.value = false
  }
}

const searchLectures = (keyword) => loadLectures(keyword || '')

async function onLectureChange(id) {
  const found = lectures.value.find((l) => String(l.id) === String(id))
  selectedLectureId.value = id ? String(id) : ''
  if (!found) {
    // 后面几步都依赖 selectedLecture，找不到就别发请求
    return
  }
  roster.page = 1
  roster.status = ''
  recordsQuery.page = 1
  selectedRows.value = []
  await refreshAfterAction()
}

/* ==================== 名单与汇总 ==================== */
const roster = reactive({ page: 1, pageSize: 10, status: '' })
const rosterRows = ref([])
const rosterTotal = ref(0)
const rosterLoading = ref(false)
const rosterError = ref(false)
const selectedRows = ref([])
const actingId = ref(null)
const batchChecking = ref(false)

const stats = reactive({
  registrationCount: null,
  checkinCount: null,
  attendanceRate: null,
  feedbackCount: null
})

const STATUS_OPTIONS = [
  { value: 'REGISTERED', label: '已报名（待签到）' },
  { value: 'CHECKED_IN', label: '已签到' },
  { value: 'ATTENDED', label: '已听讲' },
  { value: 'EVALUATED', label: '已评价' },
  { value: 'WAITLISTED', label: '候补' },
  { value: 'NO_SHOW', label: '未到场' }
]

/** 只有「已报名」才能核销，其余行的复选框置灰（后端同样只认 REGISTERED） */
const isCheckinable = (row) => row.status === 'REGISTERED'

const onSelectionChange = (rows) => {
  selectedRows.value = rows
}

async function loadRoster() {
  if (!selectedLectureId.value) return
  rosterLoading.value = true
  rosterError.value = false
  try {
    const data = await getLectureRegistrations(selectedLectureId.value, {
      page: roster.page,
      pageSize: roster.pageSize,
      status: roster.status || undefined
    })
    rosterRows.value = data?.records || []
    rosterTotal.value = Number(data?.total || 0)
    selectedRows.value = []
  } catch {
    rosterError.value = true
    rosterRows.value = []
    rosterTotal.value = 0
  } finally {
    rosterLoading.value = false
  }
}

async function loadStats() {
  if (!selectedLectureId.value) return
  try {
    const data = await getLectureStats(selectedLectureId.value)
    stats.registrationCount = data?.registrationCount ?? 0
    stats.checkinCount = data?.checkinCount ?? 0
    stats.attendanceRate = data?.attendanceRate ?? 0
    stats.feedbackCount = data?.feedbackCount ?? 0
  } catch {
    // 汇总失败不阻断名单：卡片保留上次值，名单照常可操作
  }
}

async function refreshAfterAction() {
  await Promise.all([loadRoster(), loadStats(), loadCheckinRecords()])
}

function onRosterPageChange(page) {
  roster.page = page
  loadRoster()
}

function onRosterFilterChange() {
  roster.page = 1
  loadRoster()
}

/* ==================== 核销 / 听讲 / 候补转正 / 未签到 ==================== */

/** 核销（单条或批量）共用：后端逐条校验，返回 successCount + 失败明细 */
async function doCheckin(ids) {
  if (!ids.length) return
  batchChecking.value = true
  try {
    const res = await checkinBatch({
      lectureId: selectedLectureId.value,
      registrationIds: ids
    })
    const ok = res?.successCount ?? 0
    const failed = res?.failedItems || []
    if (failed.length) {
      const reasons = [...new Set(failed.map((f) => f.reason).filter(Boolean))].slice(0, 2)
      ElMessage.warning(
        `核销成功 ${ok} 人，${failed.length} 人失败${reasons.length ? '：' + reasons.join('；') : ''}`
      )
    } else {
      ElMessage.success(`核销成功 ${ok} 人`)
    }
    await refreshAfterAction()
  } catch {
    // 拦截器统一提示（无权限 / 非本人讲座 等）
  } finally {
    batchChecking.value = false
  }
}

const onBatchCheckin = () => {
  const ids = selectedRows.value.filter(isCheckinable).map((r) => r.id)
  if (!ids.length) {
    ElMessage.warning('请先勾选「已报名」的学生')
    return
  }
  return doCheckin(ids)
}

async function onSingleCheckin(row) {
  actingId.value = row.id
  try {
    await doCheckin([row.id])
  } finally {
    actingId.value = null
  }
}

async function onMarkAttended(row) {
  actingId.value = row.id
  try {
    await markAttended(row.id)
    ElMessage.success(`已标记「${row.userName || '用户 #' + row.userId}」为已听讲`)
    await refreshAfterAction()
  } catch {
    // 拦截器统一提示
  } finally {
    actingId.value = null
  }
}

async function onPromote(row) {
  actingId.value = row.id
  try {
    await promoteRegistration(row.id, { remark: '空余名额，候补转正' })
    ElMessage.success(`已将「${row.userName || '用户 #' + row.userId}」候补转正`)
    await refreshAfterAction()
  } catch {
    // 拦截器统一提示（名额已满返回 20005）
  } finally {
    actingId.value = null
  }
}

async function onMarkNoShow(row) {
  try {
    await ElMessageBox.confirm(
      `确认把「${row.userName || '用户 #' + row.userId}」记为「未签到取消」吗？` +
        '该操作会释放名额，并自动让候补队首转正。',
      '未签到取消',
      { type: 'warning', confirmButtonText: '确认取消', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  actingId.value = row.id
  try {
    await markNoShow(row.id, { remark: '讲座开始后未签到，取消报名' })
    ElMessage.success('已标记为未签到取消')
    await refreshAfterAction()
  } catch {
    // 拦截器统一提示
  } finally {
    actingId.value = null
  }
}

const goDetail = (row) => router.push(`/registrations/${row.id}`)

/* ==================== 本场签到流水 ==================== */
const recordsQuery = reactive({ page: 1, pageSize: 10 })
const recordRows = ref([])
const recordTotal = ref(0)
const recordLoading = ref(false)
const recordError = ref(false)

const METHOD_MAP = { 1: '自助签到', 2: '手动核销', 3: '批量核销' }
const methodText = (m) => METHOD_MAP[m] || '—'

async function loadCheckinRecords() {
  if (!selectedLectureId.value) return
  recordLoading.value = true
  recordError.value = false
  try {
    const data = await checkinPage({
      lectureId: selectedLectureId.value,
      page: recordsQuery.page,
      pageSize: recordsQuery.pageSize
    })
    recordRows.value = data?.records || []
    recordTotal.value = Number(data?.total || 0)
  } catch {
    recordError.value = true
    recordRows.value = []
    recordTotal.value = 0
  } finally {
    recordLoading.value = false
  }
}

function onRecordPageChange(page) {
  recordsQuery.page = page
  loadCheckinRecords()
}

/* ==================== 签到码复制 ==================== */
async function copySignCode() {
  const code = selectedLecture.value?.signCode
  if (!code) return
  try {
    await navigator.clipboard.writeText(code)
    ElMessage.success('签到码已复制')
  } catch {
    ElMessage.warning('浏览器不允许自动复制，请手动选中签到码')
  }
}

/* ==================== 进入页面 ==================== */
onMounted(async () => {
  if (isStudent.value) {
    await loadMyRegistrations()
    return
  }
  if (!canManage.value) return

  await loadLectures('')
  const fromQuery = route.query.lectureId
  if (!fromQuery) return

  // 从讲座详情页"开始签到"跳过来：带上 ?lectureId=xxx，直接选中并拉名单
  const id = String(fromQuery)
  if (!lectures.value.some((l) => String(l.id) === id)) {
    try {
      const detail = await getLectureDetail(id)
      if (detail) {
        lectures.value = [detail, ...lectures.value]
      }
    } catch {
      // 拿不到详情就当没带参数，让用户自己在下拉里选
      return
    }
  }
  selectedLectureId.value = id
  await onLectureChange(id)
})
</script>

<style scoped>
.section {
  margin-bottom: 16px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}

.head-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.head-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.card-title {
  font-size: 14px;
  font-weight: 500;
}

.lecture-title {
  font-size: 13px;
  color: var(--el-text-color-regular);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.sign-code-box {
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.sign-code-box b {
  font-family: 'JetBrains Mono', 'Cascadia Mono', Consolas, monospace;
  letter-spacing: 1px;
  color: var(--el-color-primary);
}

.picker-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  margin: 4px 0 12px;
}

.summary {
  display: flex;
  gap: 12px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.summary-item {
  flex: 1 1 120px;
  padding: 10px 14px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
}

.summary-label {
  display: block;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.summary-value {
  font-size: 20px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.summary-value.is-ok {
  color: var(--el-color-success);
}

.summary-value.is-warn {
  color: var(--el-color-warning);
}

.opt-main {
  margin-right: 10px;
}

.opt-meta {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.sub {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.tip {
  margin: 8px 0 0;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>