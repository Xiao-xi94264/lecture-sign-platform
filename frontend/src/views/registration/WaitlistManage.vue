<template>
  <div class="page">
    <el-card shadow="never">
      <div class="filter-bar">
        <span class="label">讲座ID</span>
        <el-input
          v-model="lectureId"
          placeholder="输入讲座ID后查询"
          style="width: 220px"
          @keyup.enter="reload"
        />
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer" />
        <el-tag v-if="capacityText" type="info" effect="plain">容量：{{ capacityText }}</el-tag>
      </div>

      <el-tabs v-model="activeTab" @tab-change="reload">
        <el-tab-pane label="候补队列（转正）" name="waitlist">
          <el-alert
            type="info"
            :closable="false"
            show-icon
            title="候补按队号先来先得；有人取消报名释放名额时，队首会自动转正并写入状态日志。"
            style="margin-bottom: 12px"
          />
          <PaginationTable
            v-model:page="waitlistQuery.page"
            v-model:page-size="waitlistQuery.pageSize"
            :data="waitlist"
            :columns="waitlistColumns"
            :total="waitlistTotal"
            :loading="loading"
            :error="error"
            :error-text="errorText"
            @change="loadWaitlist"
            @retry="loadWaitlist"
          >
            <template #operator="{ row }">用户 #{{ row.userId }}</template>
            <template #queueNo="{ row }">
              <el-tag v-if="row.queueNo === 1" type="danger" effect="dark">队首 {{ row.queueNo }}</el-tag>
              <el-tag v-else type="warning" effect="plain">{{ row.queueNo }}</el-tag>
            </template>
            <template #actions="{ row }">
              <el-button link type="primary" :loading="actingId === row.id" @click="openPromote(row)">转正</el-button>
              <el-button link @click="goDetail(row.id)">详情</el-button>
            </template>
          </PaginationTable>
        </el-tab-pane>

        <el-tab-pane label="报名名单（审核 / 未签到取消）" name="all">
          <el-alert
            type="info"
            :closable="false"
            show-icon
            title="这里处理异常分支：审核报名、未签到取消。现场核销签到、标记听讲请到「签到核销」页选讲座后操作。"
            style="margin-bottom: 12px"
          />
          <PaginationTable
            v-model:page="allQuery.page"
            v-model:page-size="allQuery.pageSize"
            :data="registrations"
            :columns="registrationColumns"
            :total="registrationTotal"
            :loading="loading"
            :error="error"
            :error-text="errorText"
            @change="loadRegistrations"
            @retry="loadRegistrations"
          >
            <template #operator="{ row }">用户 #{{ row.userId }}</template>
            <template #status="{ row }">
              <el-tag :type="statusTagType(row.status)" effect="light">{{ row.statusText }}</el-tag>
            </template>
            <template #actions="{ row }">
              <el-button
                v-if="row.status === 'REGISTERED'"
                link
                type="success"
                :loading="actingId === row.id"
                @click="handleApprove(row)"
              >审核</el-button>
              <el-button
                v-if="row.status === 'REGISTERED'"
                link
                type="warning"
                :loading="actingId === row.id"
                @click="openNoShow(row)"
              >未签到取消</el-button>
              <el-button link @click="goDetail(row.id)">详情</el-button>
            </template>
          </PaginationTable>
        </el-tab-pane>
      </el-tabs>
    </el-card>

    <FormDialog v-model="dialogVisible" :title="dialogTitle" :submitting="acting" @submit="submitDialog">
      <el-form label-width="80px">
        <el-form-item label="备注">
          <el-input v-model="dialogRemark" type="textarea" :rows="3" placeholder="会写入 status_log，答辩时可作为流转依据" />
        </el-form-item>
      </el-form>
    </FormDialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import PaginationTable from '@/components/PaginationTable.vue'
import FormDialog from '@/components/FormDialog.vue'
import {
  approveRegistration,
  getLectureRegistrations,
  getWaitlist,
  markNoShow,
  promoteRegistration
} from '@/api/registration'

/**
 * 报名与候补管理（lhg）
 * 两个视图：候补队列（负责转正）与全部报名（负责审核 / 未签到取消）。
 * 名额判断全部在后端：转正前会再查一次剩余名额，满了返回 20005，前端不做"看起来放得下"的猜测。
 */
const router = useRouter()

const lectureId = ref('')
const activeTab = ref('waitlist')
const loading = ref(false)
const error = ref(false)
const errorText = ref('')
const acting = ref(false)
const actingId = ref(null)

const waitlist = ref([])
const waitlistTotal = ref(0)
const waitlistQuery = reactive({ page: 1, pageSize: 10 })

const registrations = ref([])
const registrationTotal = ref(0)
const allQuery = reactive({ page: 1, pageSize: 10 })

const dialogVisible = ref(false)
const dialogRemark = ref('')
const dialogAction = ref('')
const dialogRow = ref(null)

const waitlistColumns = [
  { prop: 'queueNo', label: '队号', slot: 'queueNo', width: 100, align: 'center', tooltip: false },
  { prop: 'userId', label: '报名人', slot: 'operator', width: 160 },
  { prop: 'appliedAt', label: '报名时间', minWidth: 170 },
  { prop: 'remark', label: '备注', minWidth: 180 },
  { prop: 'id', label: '操作', slot: 'actions', width: 160, align: 'right', tooltip: false }
]

const registrationColumns = [
  { prop: 'userId', label: '报名人', slot: 'operator', width: 160 },
  { prop: 'status', label: '状态', slot: 'status', width: 140 },
  { prop: 'appliedAt', label: '报名时间', minWidth: 170 },
  { prop: 'remark', label: '备注', minWidth: 180 },
  { prop: 'id', label: '操作', slot: 'actions', width: 220, align: 'right', tooltip: false }
]

const capacityText = computed(() => {
  const first = waitlist.value[0] || registrations.value[0]
  if (!first) {
    return ''
  }
  return first.lectureCapacity ? `${first.lectureCapacity} 人` : '不限'
})

const dialogTitle = computed(() => (dialogAction.value === 'PROMOTE' ? '候补转正' : '未签到取消'))

const reload = () => {
  if (!lectureId.value) {
    ElMessage.warning('请先输入讲座ID')
    return
  }
  if (activeTab.value === 'waitlist') {
    waitlistQuery.page = 1
    loadWaitlist()
  } else {
    allQuery.page = 1
    loadRegistrations()
  }
}

const loadWaitlist = async () => {
  loading.value = true
  error.value = false
  try {
    const data = await getWaitlist({
      lectureId: lectureId.value,
      page: waitlistQuery.page,
      pageSize: waitlistQuery.pageSize
    })
    waitlist.value = data?.records || []
    waitlistTotal.value = data?.total || 0
  } catch (e) {
    error.value = true
    errorText.value = e?.message || '请求失败'
    waitlist.value = []
  } finally {
    loading.value = false
  }
}

const loadRegistrations = async () => {
  loading.value = true
  error.value = false
  try {
    const data = await getLectureRegistrations(lectureId.value, {
      page: allQuery.page,
      pageSize: allQuery.pageSize
    })
    registrations.value = data?.records || []
    registrationTotal.value = data?.total || 0
  } catch (e) {
    error.value = true
    errorText.value = e?.message || '请求失败'
    registrations.value = []
  } finally {
    loading.value = false
  }
}

const openPromote = (row) => {
  dialogAction.value = 'PROMOTE'
  dialogRow.value = row
  dialogRemark.value = '空余名额，候补转正'
  dialogVisible.value = true
}

const openNoShow = (row) => {
  dialogAction.value = 'MARK_NO_SHOW'
  dialogRow.value = row
  dialogRemark.value = '讲座开始后未签到，取消报名'
  dialogVisible.value = true
}

const submitDialog = async () => {
  acting.value = true
  try {
    if (dialogAction.value === 'PROMOTE') {
      await promoteRegistration(dialogRow.value.id, { remark: dialogRemark.value })
      ElMessage.success('已转正')
      dialogVisible.value = false
      loadWaitlist()
      return
    }
    await markNoShow(dialogRow.value.id, { remark: dialogRemark.value })
    ElMessage.success('已标记未签到取消')
    dialogVisible.value = false
    loadRegistrations()
  } finally {
    acting.value = false
  }
}

const handleApprove = async (row) => {
  actingId.value = row.id
  try {
    await approveRegistration(row.id, { remark: '主讲人审核通过' })
    ElMessage.success('审核通过')
    loadRegistrations()
  } finally {
    actingId.value = null
  }
}

const goDetail = (id) => router.push(`/registrations/${id}`)

const statusTagType = (status) => {
  const map = {
    REGISTERED: 'success',
    WAITLISTED: 'warning',
    CHECKED_IN: 'primary',
    ATTENDED: 'primary',
    EVALUATED: 'info',
    ARCHIVED: 'info',
    NO_SHOW: 'danger',
    CANCELLED: 'info'
  }
  return map[status] || 'info'
}

onMounted(() => {
  // 从"讲座详情"跳过来时带 ?lectureId=xxx，直接查
  const fromRoute = router.currentRoute.value.query.lectureId
  if (fromRoute) {
    lectureId.value = String(fromRoute)
    reload()
  }
})
</script>

<style scoped>
.page {
  padding: 16px;
}

.filter-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 8px;
}

.label {
  color: #606266;
  font-size: 14px;
}

.spacer {
  flex: 1;
}
</style>