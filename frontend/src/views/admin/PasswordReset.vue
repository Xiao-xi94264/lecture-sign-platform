<template>
  <div class="page">
    <el-card shadow="never">
      <div class="filter-bar">
        <el-input
          v-model="query.keyword"
          placeholder="学号 / 姓名"
          clearable
          style="width: 220px"
          @keyup.enter="reload"
        />
        <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 150px">
          <el-option label="待审核" :value="0" />
          <el-option label="已重置" :value="1" />
          <el-option label="已拒绝" :value="2" />
        </el-select>
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer" />
        <el-tag v-if="pendingCount" type="warning" effect="dark">待处理 {{ pendingCount }} 条</el-tag>
      </div>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
        title="核对学号与姓名是否对应同一个人，再点「通过」；通过后该账号密码重置为初始密码 LSP@2026，请当面告知学生。"
      />

      <PaginationTable
        v-model:page="query.page"
        v-model:page-size="query.pageSize"
        :data="records"
        :columns="columns"
        :total="total"
        :loading="loading"
        :error="error"
        :error-text="errorText"
        @change="load"
        @retry="load"
      >
        <template #status="{ row }">
          <el-tag :type="statusType(row.status)" effect="light">{{ row.statusName }}</el-tag>
        </template>
        <template #contact="{ row }">
          <span>{{ row.contact || '—' }}</span>
        </template>
        <template #reason="{ row }">
          <span class="muted">{{ row.reason || '—' }}</span>
        </template>
        <template #actions="{ row }">
          <template v-if="row.status === 0">
            <el-button link type="success" :loading="actingId === row.id" @click="approve(row)">通过并重置</el-button>
            <el-button link type="danger" :loading="actingId === row.id" @click="reject(row)">拒绝</el-button>
          </template>
          <span v-else class="muted">{{ row.remark || '—' }}</span>
        </template>
      </PaginationTable>
    </el-card>

    <el-dialog v-model="resultVisible" title="已重置为初始密码" width="420px">
      <p>学号 <b>{{ currentRow?.studentNo }}</b>（{{ currentRow?.realName }}）的密码已重置：</p>
      <div class="pwd-box">{{ initialPassword }}</div>
      <p class="muted">请当面告知学生，登录后到「个人中心 → 修改密码」自行修改。</p>
      <template #footer>
        <el-button type="primary" @click="resultVisible = false">知道了</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import PaginationTable from '@/components/PaginationTable.vue'
import {
  approvePasswordReset,
  pagePasswordResets,
  rejectPasswordReset
} from '@/api/auth'

/**
 * 密码重置审核（管理员）。
 *
 * 学生只能在登录页"提交申请"，真正的改密动作在这里。
 * 通过后后端把密码写成初始密码并返回明文，页面用弹窗展示一次——
 * 明文不落库、也不进列表接口，避免管理员列表页被旁人一眼看到所有人的密码。
 */
const query = reactive({ page: 1, pageSize: 10, keyword: '', status: null })
const records = ref([])
const total = ref(0)
const loading = ref(false)
const error = ref(false)
const errorText = ref('')
const actingId = ref(null)

const resultVisible = ref(false)
const currentRow = ref(null)
const initialPassword = ref('')

const pendingCount = computed(() => records.value.filter((item) => item.status === 0).length)

const columns = [
  { prop: 'studentNo', label: '学号', width: 140 },
  { prop: 'realName', label: '姓名', width: 110 },
  { prop: 'contact', label: '联系方式', slot: 'contact', minWidth: 150 },
  { prop: 'reason', label: '申请说明', slot: 'reason', minWidth: 200 },
  { prop: 'createTime', label: '提交时间', minWidth: 170 },
  { prop: 'status', label: '状态', slot: 'status', width: 100 },
  { prop: 'id', label: '操作', slot: 'actions', minWidth: 200, align: 'right', tooltip: false }
]

const statusType = (status) => (status === 1 ? 'success' : status === 2 ? 'danger' : 'warning')

async function load() {
  loading.value = true
  error.value = false
  try {
    const data = await pagePasswordResets({
      page: query.page,
      pageSize: query.pageSize,
      keyword: query.keyword || undefined,
      status: query.status === '' ? undefined : query.status
    })
    records.value = data.records || []
    total.value = data.total || 0
  } catch (e) {
    error.value = true
    errorText.value = e?.message || '加载失败'
  } finally {
    loading.value = false
  }
}

function reload() {
  query.page = 1
  load()
}

async function approve(row) {
  try {
    await ElMessageBox.confirm(
      `确认把学号 ${row.studentNo}（${row.realName}）的密码重置为初始密码？`,
      '通过申请',
      { type: 'warning', confirmButtonText: '通过并重置', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  actingId.value = row.id
  try {
    const pwd = await approvePasswordReset(row.id)
    currentRow.value = row
    initialPassword.value = pwd || 'LSP@2026'
    resultVisible.value = true
    await load()
  } catch {
    // 提示由拦截器统一给出
  } finally {
    actingId.value = null
  }
}

async function reject(row) {
  let remark = ''
  try {
    const result = await ElMessageBox.prompt(
      `拒绝学号 ${row.studentNo}（${row.realName}）的重置申请，请填写原因（会显示给学生）`,
      '拒绝申请',
      {
        type: 'warning',
        inputPlaceholder: '如：姓名与学号不匹配，请携带学生证到教务处',
        confirmButtonText: '确认拒绝',
        cancelButtonText: '取消'
      }
    )
    remark = result.value || ''
  } catch {
    return
  }
  actingId.value = row.id
  try {
    await rejectPasswordReset(row.id, { remark })
    ElMessage.success('已拒绝该申请')
    await load()
  } catch {
    // 提示由拦截器统一给出
  } finally {
    actingId.value = null
  }
}

onMounted(load)
</script>

<style scoped>
.filter-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.spacer {
  flex: 1;
}

.muted {
  color: var(--el-text-color-secondary);
}

.pwd-box {
  padding: 10px 14px;
  margin: 10px 0;
  background: var(--el-fill-color-light);
  border-radius: 8px;
  font-size: 18px;
  font-weight: 600;
  letter-spacing: 1px;
  text-align: center;
}
</style>