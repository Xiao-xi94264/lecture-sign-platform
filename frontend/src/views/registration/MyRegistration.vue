<template>
  <div class="page">
    <el-card shadow="never">
      <div class="filter-bar">
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 160px">
          <el-option v-for="item in statusOptions" :key="item.value" :label="item.label" :value="item.value" />
        </el-select>
        <el-input
          v-model="query.keyword"
          placeholder="按备注关键字搜索"
          clearable
          style="width: 220px"
          @keyup.enter="handleSearch"
        />
        <el-button type="primary" @click="handleSearch">查询</el-button>
        <el-button @click="handleReset">重置</el-button>
        <div class="spacer" />
        <el-button :loading="loading" @click="load">刷新</el-button>
      </div>

      <PaginationTable
        v-model:page="query.page"
        v-model:page-size="query.pageSize"
        :data="list"
        :columns="columns"
        :total="total"
        :loading="loading"
        :error="error"
        :error-text="errorText"
        @change="load"
        @retry="load"
      >
        <!-- 讲座：标题 + 时间地点，讲座信息由后端从 lecture 域回填，前端不再发请求 -->
        <template #lecture="{ row }">
          <div class="lecture-cell">
            <el-link type="primary" :underline="false" @click="goLecture(row.lectureId)">
              {{ row.lectureTitle || `讲座 #${row.lectureId}` }}
            </el-link>
            <span class="sub">{{ formatTime(row.lectureStartTime) }} · {{ row.lectureLocation || '地点待定' }}</span>
          </div>
        </template>

        <template #status="{ row }">
          <el-tag :type="statusTagType(row.status)" effect="light">{{ row.statusText }}</el-tag>
          <span v-if="row.status === 'WAITLISTED'" class="sub queue">
            队号 {{ row.queueNo }}<template v-if="row.waitlistAhead > 0">（前面还有 {{ row.waitlistAhead }} 人）</template>
          </span>
        </template>

        <template #appliedAt="{ row }">{{ formatTime(row.appliedAt) }}</template>

        <template #actions="{ row }">
          <el-button link type="primary" @click="goDetail(row.id)">详情</el-button>
          <el-button
            v-if="canCancel(row)"
            link
            type="danger"
            :loading="cancelingId === row.id"
            @click="handleCancel(row)"
          >取消报名</el-button>
        </template>
      </PaginationTable>
    </el-card>
  </div>
</template>

<script setup>
import { onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import PaginationTable from '@/components/PaginationTable.vue'
import { cancelRegistration, getMyRegistrations } from '@/api/registration'

/**
 * 我的报名（lhg）
 * 覆盖场景：报名记录分页、状态筛选、候补队号展示、取消报名（含取消后队首自动转正的提示）。
 */
const router = useRouter()

const statusOptions = [
  { label: '已报名', value: 'REGISTERED' },
  { label: '候补中', value: 'WAITLISTED' },
  { label: '已签到', value: 'CHECKED_IN' },
  { label: '已听讲', value: 'ATTENDED' },
  { label: '已评价', value: 'EVALUATED' },
  { label: '已归档', value: 'ARCHIVED' },
  { label: '未签到取消', value: 'NO_SHOW' },
  { label: '已取消', value: 'CANCELLED' }
]

const columns = [
  { prop: 'lectureId', label: '讲座', slot: 'lecture', minWidth: 260 },
  { prop: 'status', label: '状态', slot: 'status', width: 200 },
  { prop: 'appliedAt', label: '报名时间', slot: 'appliedAt', width: 170 },
  { prop: 'remark', label: '备注', minWidth: 180 },
  { prop: 'id', label: '操作', slot: 'actions', width: 160, align: 'right', tooltip: false }
]

const query = reactive({ page: 1, pageSize: 10, status: '', keyword: '' })
const list = ref([])
const total = ref(0)
const loading = ref(false)
const error = ref(false)
const errorText = ref('')
const cancelingId = ref(null)

const load = async () => {
  loading.value = true
  error.value = false
  try {
    const data = await getMyRegistrations({
      page: query.page,
      pageSize: query.pageSize,
      status: query.status || undefined,
      keyword: query.keyword || undefined
    })
    list.value = data?.records || []
    total.value = data?.total || 0
  } catch (e) {
    error.value = true
    errorText.value = e?.message || '请求失败'
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const handleSearch = () => {
  query.page = 1
  load()
}

const handleReset = () => {
  query.status = ''
  query.keyword = ''
  query.page = 1
  load()
}

const canCancel = (row) => row.status === 'REGISTERED' || row.status === 'WAITLISTED'

const handleCancel = async (row) => {
  const tip = row.status === 'REGISTERED'
    ? '取消后将释放名额，候补队首会自动转正。确定取消吗？'
    : '取消后将从候补队列中移除。确定取消吗？'
  try {
    await ElMessageBox.confirm(tip, '取消报名', { type: 'warning', confirmButtonText: '确定取消' })
  } catch {
    return // 用户点了取消
  }
  cancelingId.value = row.id
  try {
    await cancelRegistration(row.id)
    ElMessage.success('已取消报名')
    load()
  } finally {
    cancelingId.value = null
  }
}

const goDetail = (id) => router.push(`/registrations/${id}`)
const goLecture = (id) => router.push(`/lectures/${id}`)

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

const formatTime = (value) => (value ? String(value).replace('T', ' ').slice(0, 16) : '-')

onMounted(load)
</script>

<style scoped>
.page {
  padding: 16px;
}

.filter-bar {
  display: flex;
  gap: 12px;
  align-items: center;
  margin-bottom: 16px;
  flex-wrap: wrap;
}

.spacer {
  flex: 1;
}

.lecture-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.sub {
  font-size: 12px;
  color: #909399;
}

.queue {
  margin-left: 8px;
}
</style>