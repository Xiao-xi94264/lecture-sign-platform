<template>
  <el-card shadow="never" class="section">
    <template #header><span class="section-title">讲座评价</span></template>

    <!-- 提交表单：仅本人已报名的学生视角展示；是否已听讲由后端校验（31002） -->
    <div v-if="canFeedback && registrationId" class="feedback-form">
      <el-rate v-model="form.score" :max="5" />
      <el-input
        v-model="form.content"
        type="textarea"
        :rows="3"
        maxlength="500"
        show-word-limit
        placeholder="分享你的听课感受（可空）"
      />
      <div class="form-row">
        <el-checkbox v-model="form.anonymous">匿名评价</el-checkbox>
        <el-button type="primary" :loading="submitting" @click="onSubmit">提交评价</el-button>
      </div>
    </div>

    <EmptyState v-if="loading" type="loading" />
    <EmptyState v-else-if="loadError" type="error" description="评价加载失败">
      <el-button @click="loadList">重试</el-button>
    </EmptyState>
    <EmptyState v-else-if="!list.length" type="empty" description="暂无评价，欢迎留下第一条反馈" />

    <ul v-else class="feedback-list">
      <li v-for="item in list" :key="item.id" class="feedback-item">
        <div class="item-head">
          <el-rate :model-value="item.score" disabled />
          <span class="item-user">{{ displayName(item) }}</span>
          <span class="item-time">{{ formatTime(item.createTime) }}</span>
        </div>
        <p v-if="item.content" class="item-content">{{ item.content }}</p>
      </li>
    </ul>

    <el-pagination
      v-if="total > pageSize"
      class="pager"
      layout="total, prev, pager, next"
      :current-page="query.page"
      :page-size="query.pageSize"
      @current-change="onPageChange"
    />
  </el-card>
</template>

<script setup>
import { onMounted, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { feedbackCreate, feedbackPage } from '@/api/feedback'
import EmptyState from '@/components/EmptyState.vue'

/**
 * 讲座评价面板（owner: lqk）。
 *
 * 以独立组件挂在讲座详情页（zjx 页面），职责：
 *  - 拉取本讲座评价列表（只读，已落地）；
 *  - 本人报名单学生视角展示提交表单，提交走 feedbackCreate 写链路。
 *
 * 写链路待报名域状态推进端口接通；提交失败由请求拦截器统一弹错，
 * 未听讲 / 重复评价 / 评分越界等由后端兜底对应错误码。
 *
 * @prop {Number|String} lectureId    讲座 ID
 * @prop {Number|String} registrationId 本人报名单 ID，未报名时不传，仅展示列表
 * @prop {Boolean} canFeedback       是否展示提交表单（学生视角）
 */
const props = defineProps({
  lectureId: { type: [Number, String], default: null },
  registrationId: { type: [Number, String], default: null },
  canFeedback: { type: Boolean, default: false }
})

const list = ref([])
const total = ref(0)
const loading = ref(false)
const loadError = ref(false)
const submitting = ref(false)

const pageSize = 10
const query = reactive({ page: 1, pageSize })

const form = reactive({ score: 0, content: '', anonymous: false })

const loadList = async () => {
  if (props.lectureId == null) return
  loading.value = true
  loadError.value = false
  try {
    const data = await feedbackPage({ lectureId: props.lectureId, ...query })
    list.value = data?.records || []
    total.value = data?.total || 0
  } catch {
    loadError.value = true
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const onSubmit = async () => {
  if (!props.registrationId) {
    ElMessage.warning('当前没有可评价的报名单')
    return
  }
  if (!form.score || form.score < 1) {
    ElMessage.warning('请先选择评分')
    return
  }
  submitting.value = true
  try {
    await feedbackCreate({
      registrationId: props.registrationId,
      score: form.score,
      content: form.content?.trim() || null,
      anonymous: form.anonymous ? 1 : 0
    })
    ElMessage.success('评价成功')
    form.score = 0
    form.content = ''
    form.anonymous = false
    query.page = 1
    await loadList()
  } catch (e) {
    ElMessage.error(e?.message || '评价提交失败')
  } finally {
    submitting.value = false
  }
}

const onPageChange = (page) => {
  query.page = page
  loadList()
}

const displayName = (item) => {
  if (item.anonymous === 1) return '匿名用户'
  return item.userName || '热心听众'
}

const formatTime = (value) => (value ? String(value).replace('T', ' ').slice(0, 16) : '-')

watch(() => props.lectureId, () => {
  query.page = 1
  loadList()
})

onMounted(loadList)
</script>

<style scoped>
.section {
  margin-top: 16px;
}

.section-title {
  font-weight: 600;
  color: #303133;
}

.feedback-form {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-bottom: 16px;
}

.form-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.feedback-list {
  list-style: none;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.feedback-item {
  padding-bottom: 12px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.feedback-item:last-child {
  border-bottom: none;
}

.item-head {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.item-user {
  font-size: 13px;
  font-weight: 600;
  color: #303133;
}

.item-time {
  font-size: 12px;
  color: #909399;
}

.item-content {
  margin: 8px 0 0;
  font-size: 13px;
  line-height: 1.7;
  color: #303133;
  white-space: pre-wrap;
}

.pager {
  margin-top: 16px;
  justify-content: flex-end;
}
</style>
