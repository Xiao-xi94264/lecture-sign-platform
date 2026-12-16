<template>
  <div class="page">
    <el-card shadow="never">
      <div class="filter-bar">
        <span class="label">讲座ID</span>
        <el-input
          v-model="lectureId"
          placeholder="只看某一场就填讲座ID，留空看全部"
          clearable
          style="width: 260px"
          @keyup.enter="reload"
          @clear="reload"
        />
        <el-button type="primary" @click="reload">查询</el-button>
        <div class="spacer" />
        <span class="summary">
          共 <b>{{ total }}</b> 条评价
          <template v-if="avgScore !== null">· 平均 <b>{{ avgScore }}</b> 分</template>
        </span>
      </div>

      <el-alert
        type="info"
        :closable="false"
        show-icon
        :title="hintText"
        style="margin-bottom: 12px"
      />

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
        <template #lecture="{ row }">
          <div class="lecture-cell">
            <span class="lecture-title">{{ row.lectureTitle || `讲座 #${row.lectureId}` }}</span>
            <span class="lecture-id">#{{ row.lectureId }}</span>
          </div>
        </template>
        <template #score="{ row }">
          <el-rate :model-value="row.score" disabled size="small" />
        </template>
        <template #content="{ row }">
          <span v-if="row.content" class="content-text">{{ row.content }}</span>
          <span v-else class="muted">（只打分，没写评语）</span>
        </template>
        <template #anonymous="{ row }">
          <el-tag v-if="row.anonymous === 1" type="info" effect="plain" size="small">
            {{ isStudent ? '匿名提交' : '匿名' }}
          </el-tag>
          <span v-else class="muted">{{ isStudent ? '实名' : '热心听众' }}</span>
        </template>
        <template #actions="{ row }">
          <el-button link type="primary" @click="goLecture(row.lectureId)">看讲座</el-button>
        </template>
      </PaginationTable>
    </el-card>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import PaginationTable from '@/components/PaginationTable.vue'
import { feedbackMine } from '@/api/feedback'
import { useUserStore } from '@/stores/user'

/**
 * 我的评价（三端共用）
 *
 * 同一个页面、同一个接口 GET /feedbacks/mine，后端按角色切数据口径：
 *  - 学生：我提交过的评价；
 *  - 主办方：我名下讲座收到的评价；
 *  - 管理员：全站评价。
 * 评价本身由学生在讲座详情页提交（FeedbackPanel），这里只读，不提供删除/回复，
 * 论文范围外的功能不做半成品。
 */
const router = useRouter()
const userStore = useUserStore()

const roleCode = computed(() => Number(userStore.roleCode))
const isStudent = computed(() => roleCode.value === 1)
const isAdmin = computed(() => roleCode.value === 3)

const lectureId = ref('')
const list = ref([])
const total = ref(0)
const loading = ref(false)
const error = ref(false)
const errorText = ref('')

const query = reactive({ page: 1, pageSize: 10 })

const hintText = computed(() => {
  if (isStudent.value) return '这里是我提交过的评价；想去评价别的讲座，进讲座详情页即可。'
  if (isAdmin.value) return '全站评价，按评价时间倒序；匿名评价不显示评价人。'
  return '只显示我名下讲座收到的评价；匿名评价不显示评价人，列表按评价时间倒序。'
})

const columns = computed(() => {
  const base = [
    { prop: 'lectureTitle', label: '讲座', slot: 'lecture', minWidth: 260 },
    { prop: 'score', label: '评分', slot: 'score', width: 150, align: 'center', tooltip: false },
    { prop: 'content', label: '评语', slot: 'content', minWidth: 300 },
    { prop: 'anonymous', label: isStudent.value ? '提交方式' : '评价人', slot: 'anonymous', width: 110, align: 'center' },
    { prop: 'createTime', label: '评价时间', minWidth: 170 },
    { prop: 'id', label: '操作', slot: 'actions', width: 100, align: 'right', tooltip: false }
  ]
  return base
})

const avgScore = computed(() => {
  if (!list.value.length) return null
  const sum = list.value.reduce((acc, item) => acc + (Number(item.score) || 0), 0)
  return (sum / list.value.length).toFixed(1)
})

const load = async () => {
  loading.value = true
  error.value = false
  try {
    const data = await feedbackMine({
      lectureId: lectureId.value ? Number(lectureId.value) : undefined,
      page: query.page,
      pageSize: query.pageSize
    })
    list.value = data?.records || []
    total.value = data?.total || 0
  } catch (e) {
    error.value = true
    errorText.value = '评价加载失败'
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

const reload = () => {
  if (lectureId.value && Number.isNaN(Number(lectureId.value))) {
    ElMessage.warning('讲座ID只能是数字')
    return
  }
  query.page = 1
  load()
}

const goLecture = (id) => router.push(`/lectures/${id}`)

onMounted(load)
</script>

<style scoped>
.filter-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
  flex-wrap: wrap;
}

.label {
  font-size: 13px;
  color: #606266;
}

.spacer {
  flex: 1;
}

.summary {
  font-size: 13px;
  color: #606266;
}

.summary b {
  color: #303133;
  font-size: 15px;
}

.lecture-cell {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.lecture-title {
  color: #303133;
  line-height: 1.5;
}

.lecture-id {
  font-size: 12px;
  color: #909399;
}

.content-text {
  line-height: 1.7;
  white-space: pre-wrap;
}

.muted {
  color: #909399;
  font-size: 13px;
}
</style>