<template>
  <div class="data-query">
    <el-card shadow="never" class="section">
      <template #header>
        <div class="head">
          <span class="card-title">按人检索</span>
          <span class="card-hint">输入学号查学生参加过的讲座，输入工号查主办方举办过的讲座</span>
        </div>
      </template>

      <el-tabs v-model="tab" @tab-change="onTabChange">
        <el-tab-pane label="按学号 · 学生" name="student" />
        <el-tab-pane label="按工号 · 主办方" name="organizer" />
      </el-tabs>

      <div class="search-bar">
        <el-autocomplete
          v-model="keyword"
          :fetch-suggestions="fetchHints"
          :placeholder="tab === 'student' ? '学号，如 2024001（也可直接输姓名）' : '工号，如 T2019001（也可直接输姓名）'"
          clearable
          value-key="realName"
          class="search-input"
          @select="onPickHint"
          @keyup.enter="search(1)"
        >
          <template #default="{ item }">
            <div class="hint-item">
              <span class="hint-name">{{ item.realName }}</span>
              <span class="hint-no">{{ item.studentNo || item.employeeNo || '—' }}</span>
              <span class="hint-college">{{ item.college || '' }}</span>
            </div>
          </template>
        </el-autocomplete>

        <el-button type="primary" :icon="Search" :loading="loading" @click="search(1)">查询</el-button>
        <el-button v-if="result" text @click="reset">清空</el-button>
      </div>
    </el-card>

    <!-- 查询前：只给一句说明，不铺任何表格 -->
    <EmptyState
      v-if="!result && !loading"
      type="empty"
      description="还没有查询。先在上方输入学号或工号，结果会按讲座逐条列出。"
    />
    <EmptyState v-if="loading" type="loading" />
    <EmptyState v-if="error" type="error" :description="errorMsg" />

    <template v-if="result && !loading">
      <!-- 结论先行：几个数字回答"这个人到底参加了多少/办了多少" -->
      <el-row :gutter="12" class="section">
        <el-col v-for="item in summaryCards" :key="item.label" :xs="12" :sm="6" :lg="4">
          <div class="sum-card">
            <div class="sum-value">{{ item.value }}</div>
            <div class="sum-label">{{ item.label }}</div>
          </div>
        </el-col>
      </el-row>

      <el-card shadow="never" class="section">
        <template #header>
          <div class="head">
            <span class="card-title">
              {{ tab === 'student' ? `${result.student?.realName || ''} 参加的讲座` : `${result.organizer?.realName || ''} 举办的讲座` }}
            </span>
            <span class="card-hint">共 {{ result.total }} 条</span>
          </div>
        </template>

        <el-table v-if="tab === 'student'" :data="result.records" size="default" stripe>
          <el-table-column prop="title" label="讲座" min-width="200" show-overflow-tooltip />
          <el-table-column prop="speaker" label="主讲" width="110" />
          <el-table-column prop="startTime" label="开讲时间" width="170" />
          <el-table-column prop="location" label="地点" min-width="140" show-overflow-tooltip />
          <el-table-column label="座位" width="140">
            <template #default="{ row }">
              <span v-if="row.seatNo">{{ row.seatNo }}</span>
              <span v-else class="muted">未选座</span>
            </template>
          </el-table-column>
          <el-table-column label="报名状态" width="110">
            <template #default="{ row }"><StatusTag :status="row.registrationStatus" /></template>
          </el-table-column>
          <el-table-column label="签到时间" width="170">
            <template #default="{ row }">
              <span v-if="row.checkinTime">{{ row.checkinTime }}</span>
              <span v-else class="muted">未签到</span>
            </template>
          </el-table-column>
          <el-table-column label="评分" width="80">
            <template #default="{ row }">
              <span v-if="row.score">{{ row.score }} 分</span>
              <span v-else class="muted">—</span>
            </template>
          </el-table-column>
        </el-table>

        <el-table v-else :data="result.records" size="default" stripe>
          <el-table-column prop="title" label="讲座" min-width="200" show-overflow-tooltip />
          <el-table-column prop="startTime" label="开讲时间" width="170" />
          <el-table-column label="场地" min-width="150" show-overflow-tooltip>
            <template #default="{ row }">
              <span v-if="row.venueName">{{ row.venueName }}</span>
              <span v-else class="muted">{{ row.location || '未安排' }}</span>
            </template>
          </el-table-column>
          <el-table-column label="报名 / 名额" width="120">
            <template #default="{ row }">{{ row.registered }} / {{ row.capacity }}</template>
          </el-table-column>
          <el-table-column prop="checkedIn" label="签到" width="80" />
          <el-table-column label="到场率" width="100">
            <template #default="{ row }">{{ row.attendanceRate }}%</template>
          </el-table-column>
          <el-table-column label="状态" width="110">
            <template #default="{ row }"><StatusTag :status="row.status" /></template>
          </el-table-column>
        </el-table>

        <div class="pager">
          <el-pagination
            v-model:current-page="pageNum"
            :page-size="pageSize"
            :total="result.total"
            layout="prev, pager, next, total"
            background
            @current-change="search"
          />
        </div>
      </el-card>
    </template>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import { Search } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import EmptyState from '@/components/EmptyState.vue'
import StatusTag from '@/components/StatusTag.vue'
import { queryOrganizerLectures, queryStudentLectures, queryUserHints } from '@/api/query'

/**
 * 按人检索页。
 *
 * <p>设计上是"先问再答"：没查询之前页面只有输入框和一句说明，
 * 不会预加载任何表格或统计——这也是本次「数据按需呈现」要求的一部分。</p>
 *
 * <p>两个 tab 复用同一套交互：输入编号 → 回车/点查询 → 结论卡片 + 明细分页表。
 * 学生视角看"参加过什么、签没签到、给了几分"，主办方视角看"办了几场、到场率多少"。</p>
 */
const tab = ref('student')
const keyword = ref('')
const loading = ref(false)
const error = ref(false)
const errorMsg = ref('')
const result = ref(null)
const pageNum = ref(1)
const pageSize = 10

const summaryCards = computed(() => {
  const s = result.value?.summary || {}
  if (tab.value === 'student') {
    return [
      { label: '参加讲座', value: s.participated ?? 0 },
      { label: '已签到', value: s.checkedIn ?? 0 },
      { label: '未到场', value: s.noShow ?? 0 },
      { label: '候选', value: s.waitlisted ?? 0 }
    ]
  }
  return [
    { label: '举办讲座', value: s.lectureCount ?? 0 },
    { label: '累计报名', value: s.registered ?? 0 },
    { label: '累计签到', value: s.checkedIn ?? 0 },
    { label: '综合到场率', value: `${s.attendanceRate ?? 0}%` }
  ]
})

function onTabChange() {
  // 切 tab 就把上一轮结果丢掉，避免"学号的结果挂在工号 tab 下"
  reset()
}

function reset() {
  result.value = null
  error.value = false
  keyword.value = ''
  pageNum.value = 1
}

async function fetchHints(queryString, cb) {
  if (!queryString || queryString.trim().length < 2) {
    cb([])
    return
  }
  try {
    const list = await queryUserHints(queryString.trim())
    cb(list || [])
  } catch {
    cb([])
  }
}

/** 从候选里点了一个人：直接填编号并立刻查，省掉一次回车 */
function onPickHint(item) {
  keyword.value = tab.value === 'student' ? item.studentNo || item.realName : item.employeeNo || item.realName
  if (keyword.value) search(1)
}

async function search(page = 1) {
  const kw = (keyword.value || '').trim()
  if (!kw) {
    ElMessage.warning(tab.value === 'student' ? '请输入学号' : '请输入工号')
    return
  }
  loading.value = true
  error.value = false
  pageNum.value = page
  try {
    const params = tab.value === 'student'
      ? { studentNo: kw, pageNum: page, pageSize }
      : { employeeNo: kw, pageNum: page, pageSize }
    const data = tab.value === 'student'
      ? await queryStudentLectures(params)
      : await queryOrganizerLectures(params)
    result.value = data
  } catch (e) {
    error.value = true
    errorMsg.value = e?.message || (tab.value === 'student' ? '没有查到这个学号' : '没有查到这个工号')
    result.value = null
  } finally {
    loading.value = false
  }
}
</script>

<style scoped>
.section {
  margin-bottom: 16px;
}

.head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 12px;
}

.card-title {
  font-size: 14px;
  font-weight: 600;
}

.card-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.search-bar {
  display: flex;
  align-items: center;
  gap: 10px;
}

.search-input {
  width: 380px;
  max-width: 60vw;
}

.hint-item {
  display: flex;
  gap: 10px;
  font-size: 13px;
}

.hint-name {
  font-weight: 500;
}

.hint-no {
  color: var(--el-color-primary);
}

.hint-college {
  color: var(--el-text-color-secondary);
}

.sum-card {
  background: var(--el-fill-color-lighter);
  border-radius: 10px;
  padding: 14px 16px;
  text-align: center;
}

.sum-value {
  font-size: 22px;
  font-weight: 600;
  color: var(--el-color-primary);
}

.sum-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.muted {
  color: var(--el-text-color-placeholder);
}

.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
}
</style>
