<template>
  <div class="page">
    <el-card v-loading="loading" shadow="never">
      <template #header>
        <div class="header">
          <span>报名详情</span>
          <div>
            <el-button @click="$router.back()">返回</el-button>
            <el-button v-if="can('CANCEL')" type="danger" plain :loading="acting" @click="handleCancel">取消报名</el-button>
            <el-button v-if="can('PROMOTE')" type="primary" :loading="acting" @click="openPromote">转正</el-button>
            <el-button v-if="can('APPROVE')" type="success" plain :loading="acting" @click="handleApprove">审核通过</el-button>
            <el-button v-if="can('MARK_NO_SHOW')" type="warning" plain :loading="acting" @click="openNoShow">未签到取消</el-button>
          </div>
        </div>
      </template>

      <el-result
        v-if="error"
        icon="error"
        title="加载失败"
        :sub-title="errorText"
      >
        <template #extra>
          <el-button type="primary" @click="load">重新加载</el-button>
        </template>
      </el-result>

      <template v-else-if="detail">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="报名单号">{{ detail.id }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="statusTagType(detail.status)">{{ detail.statusText }}</el-tag>
            <span v-if="detail.status === 'WAITLISTED'" class="sub">
              队号 {{ detail.queueNo }}，前面还有 {{ detail.waitlistAhead ?? 0 }} 人
            </span>
          </el-descriptions-item>
          <el-descriptions-item label="讲座">{{ detail.lectureTitle || `讲座 #${detail.lectureId}` }}</el-descriptions-item>
          <el-descriptions-item label="讲座时间">{{ formatTime(detail.lectureStartTime) }}</el-descriptions-item>
          <el-descriptions-item label="地点">{{ detail.lectureLocation || '-' }}</el-descriptions-item>
          <el-descriptions-item label="容量">
            {{ detail.lectureCapacity ? `${detail.lectureCapacity} 人` : '不限' }}
          </el-descriptions-item>
          <el-descriptions-item label="报名时间">{{ formatTime(detail.appliedAt) }}</el-descriptions-item>
          <el-descriptions-item label="审核时间">{{ formatTime(detail.approvedAt) }}</el-descriptions-item>
          <el-descriptions-item label="备注" :span="2">{{ detail.remark || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-divider content-position="left">状态流转时间线</el-divider>
        <el-empty v-if="!detail.logs?.length" description="暂无流转记录" :image-size="80" />
        <el-timeline v-else>
          <el-timeline-item
            v-for="(log, index) in detail.logs"
            :key="index"
            :timestamp="formatTime(log.createTime)"
            placement="top"
            :type="timelineType(log.toStatus)"
          >
            <div class="log-line">
              <strong>{{ log.toStatusText }}</strong>
              <span v-if="log.fromStatus" class="sub">（{{ log.fromStatus }} → {{ log.toStatus }}）</span>
              <span class="sub operator">{{ operatorText(log.operatorType, log.operatorId) }}</span>
            </div>
            <div v-if="log.remark" class="sub">{{ log.remark }}</div>
          </el-timeline-item>
        </el-timeline>
      </template>
    </el-card>

    <!-- 转正 / 未签到取消共用一个弹窗组件，模式与标题由场景决定 -->
    <FormDialog
      v-model="dialogVisible"
      :title="dialogTitle"
      :submitting="acting"
      @submit="submitDialog"
    >
      <el-form label-width="80px">
        <el-form-item label="备注">
          <el-input v-model="dialogRemark" type="textarea" :rows="3" placeholder="写清原因，会记录到状态日志" />
        </el-form-item>
      </el-form>
    </FormDialog>
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import FormDialog from '@/components/FormDialog.vue'
import {
  approveRegistration,
  cancelRegistration,
  getRegistrationDetail,
  markNoShow,
  promoteRegistration
} from '@/api/registration'

/**
 * 报名详情（lhg）
 * 按钮显隐完全由后端下发的 allowedActions 决定 —— 状态机规则只写在一处，
 * 前端不再重复实现"什么状态能取消"这类判断（后端仍会再校验一次，防越权）。
 */
const route = useRoute()
const detail = ref(null)
const loading = ref(false)
const acting = ref(false)
const error = ref(false)
const errorText = ref('')

const dialogVisible = ref(false)
const dialogRemark = ref('')
const dialogAction = ref('')

const dialogTitle = computed(() => (dialogAction.value === 'PROMOTE' ? '报名审核 / 转正' : '未签到取消'))

const can = (action) => detail.value?.allowedActions?.includes(action)

const load = async () => {
  loading.value = true
  error.value = false
  try {
    detail.value = await getRegistrationDetail(route.params.id)
  } catch (e) {
    error.value = true
    errorText.value = e?.message || '请求失败'
    detail.value = null
  } finally {
    loading.value = false
  }
}

const openPromote = () => {
  dialogAction.value = 'PROMOTE'
  dialogRemark.value = '管理员手动转正'
  dialogVisible.value = true
}

const openNoShow = () => {
  dialogAction.value = 'MARK_NO_SHOW'
  dialogRemark.value = '讲座开始后未签到，系统取消'
  dialogVisible.value = true
}

const submitDialog = async () => {
  acting.value = true
  try {
    if (dialogAction.value === 'PROMOTE') {
      await promoteRegistration(detail.value.id, { remark: dialogRemark.value })
      ElMessage.success('已转正')
    } else {
      await markNoShow(detail.value.id, { remark: dialogRemark.value })
      ElMessage.success('已标记未签到取消')
    }
    dialogVisible.value = false
    load()
  } finally {
    acting.value = false
  }
}

const handleApprove = async () => {
  acting.value = true
  try {
    await approveRegistration(detail.value.id, { remark: '管理员审核通过' })
    ElMessage.success('审核通过')
    load()
  } finally {
    acting.value = false
  }
}

const handleCancel = async () => {
  try {
    await ElMessageBox.confirm('取消后将释放名额，候补队首会自动转正，确定吗？', '取消报名', { type: 'warning' })
  } catch {
    return
  }
  acting.value = true
  try {
    await cancelRegistration(detail.value.id)
    ElMessage.success('已取消报名')
    load()
  } finally {
    acting.value = false
  }
}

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

const timelineType = (status) => (status === 'NO_SHOW' || status === 'CANCELLED' ? 'danger' : 'primary')

const operatorText = (type, id) => {
  if (type === 'SYSTEM') {
    return '系统自动'
  }
  return `${type === 'ADMIN' ? '管理端' : '用户'} #${id ?? '-'}`
}

const formatTime = (value) => (value ? String(value).replace('T', ' ').slice(0, 16) : '-')

onMounted(load)
</script>

<style scoped>
.page {
  padding: 16px;
}

.header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.log-line {
  display: flex;
  align-items: center;
  gap: 8px;
}

.sub {
  font-size: 12px;
  color: #909399;
}

.operator {
  margin-left: auto;
}
</style>