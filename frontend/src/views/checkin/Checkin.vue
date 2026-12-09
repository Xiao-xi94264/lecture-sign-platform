<template>
  <div class="checkin-page">
    <!-- 自助签到（学生） -->
    <el-card v-if="isStudent" shadow="never" class="section">
      <template #header><span class="card-title">自助签到</span></template>
      <el-form inline @submit.prevent>
        <el-form-item label="讲座 ID">
          <el-input v-model="selfForm.lectureId" placeholder="请输入讲座 ID" clearable style="width: 200px" />
        </el-form-item>
        <el-form-item label="签到码">
          <el-input v-model="selfForm.checkinCode" placeholder="请输入现场签到码" clearable style="width: 200px" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="selfSubmitting" @click="onSelfCheckin">提交签到</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 批量核销（主办方 / 管理员） -->
    <el-card v-if="canManage" shadow="never" class="section">
      <template #header><span class="card-title">批量核销</span></template>
      <el-form inline @submit.prevent>
        <el-form-item label="讲座 ID">
          <el-input v-model="batchForm.lectureId" placeholder="请输入讲座 ID" clearable style="width: 200px" />
        </el-form-item>
        <el-form-item label="报名记录">
          <el-input
            v-model="batchForm.registrationText"
            placeholder="报名记录 ID，多个用逗号分隔"
            clearable
            style="width: 320px"
          />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="batchSubmitting" @click="onBatchCheckin">批量签到</el-button>
        </el-form-item>
      </el-form>
      <p class="text-muted tip">后续接入报名列表后，这里改为勾选报名记录批量核销。</p>
    </el-card>

    <!-- 签到记录：含他人报名单与核销人，仅主办方/管理员可见（后端同口径校验） -->
    <el-card v-if="canManage" shadow="never" class="section">
      <template #header>
        <div class="card-header">
          <span class="card-title">签到记录</span>
          <el-button text :icon="Refresh" @click="loadList">刷新</el-button>
        </div>
      </template>

      <EmptyState v-if="loading" type="loading" />
      <EmptyState v-else-if="loadError" type="error" description="签到记录加载失败">
        <el-button size="small" @click="loadList">重试</el-button>
      </EmptyState>
      <EmptyState v-else-if="!list.length" type="empty" description="暂无签到记录" />

      <el-table v-else :data="list" border stripe>
        <el-table-column prop="registrationId" label="报名记录" width="120" />
        <el-table-column prop="lectureId" label="讲座 ID" width="100" />
        <el-table-column prop="userName" label="学生" min-width="120" />
        <el-table-column prop="checkinTime" label="签到时间" width="170" />
        <el-table-column label="签到方式" width="100">
          <template #default="{ row }">{{ methodText(row.checkinMethod) }}</template>
        </el-table-column>
        <el-table-column prop="operatorId" label="核销人" width="120" />
        <el-table-column v-if="canManage" label="操作" width="120" fixed="right">
          <template #default="{ row }">
            <el-button
              link
              type="primary"
              :loading="attendingId === row.registrationId"
              @click="onMarkAttended(row)"
            >
              标记听讲
            </el-button>
          </template>
        </el-table-column>
      </el-table>

      <el-pagination
        class="pager"
        layout="total, prev, pager, next"
        :total="total"
        :current-page="query.page"
        :page-size="query.pageSize"
        @current-change="onPageChange"
      />
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { useUserStore } from '@/stores/user'
import { checkinCreate, checkinBatch, checkinPage, markAttended } from '@/api/checkin'
import EmptyState from '@/components/EmptyState.vue'

/**
 * 签到核销页（owner: lqk）。
 * 学生自助签到；主办方/管理员查看记录并批量核销。
 * 后端接口未就绪前，列表为空、提交由拦截器统一提示，属预期。
 */
const userStore = useUserStore()
const roleCode = computed(() => Number(userStore.roleCode))
const isStudent = computed(() => roleCode.value === 1)
const canManage = computed(() => roleCode.value === 2 || roleCode.value === 3)

const METHOD_MAP = { 1: '自助签到', 2: '手动核销', 3: '批量核销' }
const methodText = (m) => METHOD_MAP[m] || '-'

// 记录列表
const list = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref(false)
const query = reactive({ page: 1, pageSize: 10, lectureId: null })

async function loadList() {
  // 学生不展示全站签到记录，接口也会按角色拒绝，这里不发无效请求
  if (!canManage.value) return
  loading.value = true
  loadError.value = false
  try {
    const data = await checkinPage({ ...query })
    list.value = data?.records || []
    total.value = data?.total || 0
  } catch {
    loadError.value = true
  } finally {
    loading.value = false
  }
}

function onPageChange(page) {
  query.page = page
  loadList()
}

// 自助签到
const selfForm = reactive({ lectureId: '', checkinCode: '' })
const selfSubmitting = ref(false)

async function onSelfCheckin() {
  const lectureId = Number(selfForm.lectureId)
  if (!selfForm.lectureId || !selfForm.checkinCode) {
    ElMessage.warning('请填写讲座 ID 和签到码')
    return
  }
  if (Number.isNaN(lectureId)) {
    ElMessage.warning('讲座 ID 必须为数字')
    return
  }
  selfSubmitting.value = true
  try {
    await checkinCreate({ lectureId, checkinCode: selfForm.checkinCode })
    ElMessage.success('签到成功')
    selfForm.checkinCode = ''
    loadList()
  } catch {
    // 拦截器统一提示
  } finally {
    selfSubmitting.value = false
  }
}

// 批量核销
const batchForm = reactive({ lectureId: '', registrationText: '' })
const batchSubmitting = ref(false)

async function onBatchCheckin() {
  const lectureId = Number(batchForm.lectureId)
  const ids = batchForm.registrationText
    .split(/[,，\s]+/)
    .filter(Boolean)
    .map(Number)
    .filter((n) => !Number.isNaN(n))
  if (!batchForm.lectureId || !ids.length) {
    ElMessage.warning('请填写讲座 ID 和报名记录 ID')
    return
  }
  if (Number.isNaN(lectureId)) {
    ElMessage.warning('讲座 ID 必须为数字')
    return
  }
  batchSubmitting.value = true
  try {
    await checkinBatch({ lectureId, registrationIds: ids })
    ElMessage.success('批量核销完成')
    batchForm.registrationText = ''
    loadList()
  } catch {
    // 拦截器统一提示
  } finally {
    batchSubmitting.value = false
  }
}

onMounted(loadList)

// 标记已听讲（主办方 / 管理员）
const attendingId = ref(null)

async function onMarkAttended(row) {
  attendingId.value = row.registrationId
  try {
    await markAttended(row.registrationId)
    ElMessage.success('已标记为已听讲')
    loadList()
  } catch {
    // 拦截器统一提示
  } finally {
    attendingId.value = null
  }
}
</script>

<style scoped>
.section {
  margin-bottom: 16px;
}

.card-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-title {
  font-size: 14px;
  font-weight: 500;
}

.tip {
  margin: 8px 0 0;
  font-size: 12px;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
