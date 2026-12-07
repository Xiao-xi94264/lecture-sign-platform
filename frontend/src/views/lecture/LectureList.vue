<template>
  <div class="page">
    <el-card shadow="never">
      <SearchBar
        :fields="searchFields"
        :loading="loading"
        @search="applyConditions"
        @reset="applyConditions"
      >
        <template #extra>
          <el-button v-if="canManage" type="primary" @click="openCreate">
            <el-icon><Plus /></el-icon>
            <span>新建讲座</span>
          </el-button>
        </template>
      </SearchBar>

      <PaginationTable
        v-model:page="page"
        v-model:page-size="pageSize"
        :data="list"
        :columns="columns"
        :total="total"
        :loading="loading"
        :error="error"
        :error-text="errorText"
        row-key="id"
        @change="load"
        @retry="load"
      >
        <!-- 讲座：标题 + 主讲人，标题不再跳详情（详情路由下一批交付） -->
        <template #lectureInfo="{ row }">
          <div class="lecture-cell">
            <span class="title">{{ row.title }}</span>
            <span class="sub">
              {{ row.speaker }}<template v-if="row.speakerTitle">（{{ row.speakerTitle }}）</template>
            </span>
          </div>
        </template>

        <template #timeRange="{ row }">
          <div class="time-cell">
            <span>{{ formatTime(row.startTime) }}</span>
            <span class="sub">至 {{ formatTime(row.endTime) }}</span>
          </div>
        </template>

        <template #capacity="{ row }">
          <span v-if="!row.capacity" class="sub">不限</span>
          <span v-else>{{ row.capacity }}</span>
        </template>

        <template #status="{ row }">
          <StatusTag :status="row.status" kind="lecture" />
        </template>

        <template #actions="{ row }">
          <!-- 学生视角：只有一个动作，且必须后端认定「报名开放」才出现 -->
          <el-button
            v-if="isStudent"
            link
            type="primary"
            :disabled="!row.registrationOpen || appliedIds.has(String(row.id))"
            @click="handleApply(row)"
          >
            {{ appliedIds.has(String(row.id)) ? '已报名' : (row.registrationOpen ? '报名' : '未开放') }}
          </el-button>

          <!-- 主办方 / 管理员视角。必须按行判定 ownerOrAdmin，不能只看角色：
               主办方在列表里也能看到别人创建的已发布讲座，若只按 roleCode 显示按钮，
               会出现「按钮看得见、点了后端报无权限」的尴尬 -->
          <template v-if="canOperate(row)">
            <el-button v-if="row.canEdit" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button
              v-for="item in transitionsOf(row)"
              :key="item.to"
              link
              :type="item.type"
              :loading="transitioningId === row.id && transitioningTo === item.to"
              @click="handleTransition(row, item)"
            >{{ item.label }}</el-button>
            <el-button v-if="row.status === 0" link type="danger" @click="handleDelete(row)">删除</el-button>
          </template>
        </template>
      </PaginationTable>
    </el-card>

    <!-- 新建 / 编辑共用同一个弹窗，mode 决定标题与提交接口 -->
    <LectureForm
      v-model="formVisible"
      :mode="formMode"
      :lecture="editingLecture"
      @success="onFormSuccess"
    />
  </div>
</template>

<script setup>
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import SearchBar from '@/components/SearchBar.vue'
import PaginationTable from '@/components/PaginationTable.vue'
import StatusTag from '@/components/StatusTag.vue'
import LectureForm from './LectureForm.vue'
import { LECTURE_STATUS, changeLectureStatus, deleteLecture, getLectureList } from '@/api/lecture'
import { registerLecture } from '@/api/registration'
import { useUserStore } from '@/stores/user'

/**
 * 讲座列表（owner: zjx）
 *
 * 一页承担三种视角，靠角色分流动作，而不是拆成三个页面：
 *  - 学生（roleCode=1）：只读浏览 + 报名（仅 registrationOpen 为 true 时可点）；
 *  - 主办方（2）：额外可见自己创建的草稿，可新建、编辑、流转状态、删除草稿；
 *  - 管理员（3）：可见全部讲座，权限同主办方但不受 organizerId 限制。
 *
 * 可见性完全由后端 `LectureService.page` 按角色过滤，前端**不做**任何二次过滤。
 * 前端过滤只是把数据藏起来，换个请求照样能拿到，不构成权限。
 */

const userStore = useUserStore()

const isStudent = computed(() => Number(userStore.roleCode) === 1)
/** 能新建讲座的角色：主办方与管理员（后端同样校验，这里只为不显示无用按钮） */
const canManage = computed(() => [2, 3].includes(Number(userStore.roleCode)))

/**
 * 能否操作某一行（编辑 / 流转 / 删除）。
 *
 * 三条判断缺一不可：管理员全放行；主办方只能动**自己创建的**；
 * 学生一律不放行。组织者 ID 是 Long 序列化后的字符串，必须转成 String 再比，
 * 否则 `1234 === 1234` 在类型不一致时会得到 false，按钮永远不出现。
 */
const canOperate = (row) =>
  Number(userStore.roleCode) === 3 ||
  (Number(userStore.roleCode) === 2 && String(row.organizerId) === String(userStore.userId))

/* ---------------- 查询条件 ---------------- */

/**
 * 字段配置交给 SearchBar 渲染。
 * status 的 options 直接取 api/lecture.js 的 LECTURE_STATUS，避免在页面里再写一份
 * 「0 草稿 / 1 已发布」的字面量 —— 后端加状态时只改一个地方。
 */
const searchFields = [
  { key: 'keyword', label: '关键字', placeholder: '标题 / 主讲人 / 地点', width: '220px' },
  {
    key: 'status',
    label: '状态',
    type: 'select',
    width: '140px',
    options: Object.values(LECTURE_STATUS).map((s) => ({ label: s.label, value: s.code }))
  },
  {
    key: 'startRange',
    label: '开始时间',
    type: 'daterange',
    // 后端 LectureQuery 收 startFrom / startTo 两个 LocalDate，由 SearchBar 统一拆
    rangeKeys: ['startFrom', 'startTo'],
    width: '260px'
  }
]

const columns = [
  { prop: 'title', label: '讲座', slot: 'lectureInfo', minWidth: 280 },
  { prop: 'startTime', label: '时间', slot: 'timeRange', width: 190 },
  { prop: 'location', label: '地点', minWidth: 140 },
  { prop: 'organizerName', label: '主办方', width: 120 },
  { prop: 'capacity', label: '名额', slot: 'capacity', width: 90, align: 'center' },
  { prop: 'status', label: '状态', slot: 'status', width: 100, align: 'center' },
  { prop: 'id', label: '操作', slot: 'actions', minWidth: 240, align: 'right', tooltip: false }
]

/**
 * 查询条件与分页**分开持有**。
 *
 * 若把 page 混进条件对象里，用户在第 3 页改了筛选条件后要么停在空页，
 * 要么得记住手动归 1；分开之后 applyConditions 里显式 page=1，逻辑只有一处。
 */
const conditions = ref({})
const page = ref(1)
const pageSize = ref(10)

const list = ref([])
const total = ref(0)
const loading = ref(false)
const error = ref(false)
const errorText = ref('')

/** 本页内已报名的讲座 id，仅用于把按钮置灰，避免重复点击换来回一串报错 */
const appliedIds = ref(new Set())

/** SearchBar 的 search 与 reset 都带完整条件，处理逻辑相同，因此共用一个入口 */
const applyConditions = (payload) => {
  conditions.value = payload || {}
  page.value = 1
  load()
}

const load = async () => {
  loading.value = true
  error.value = false
  try {
    const data = await getLectureList({
      ...conditions.value,
      page: page.value,
      pageSize: pageSize.value
    })
    list.value = data?.records || []
    // 后端 Jackson 把 long 全序列化成字符串（防雪花 ID 精度丢失），total 必须转数字，
    // 否则 el-pagination 拿字符串比较会算出错误的页码
    total.value = Number(data?.total ?? 0)
  } catch (e) {
    error.value = true
    errorText.value = e?.message || '请求失败'
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

/* ---------------- 状态流转 ---------------- */

/**
 * 可流转目标表。**这是 LectureStateMachine 的前端镜像，只用于决定显示哪些按钮**，
 * 真正的合法性校验在后端（非法返回 11002）。前端复制一份是为了避免
 * 「先点一下，请求失败，才知道不能这么操作」这种体验。
 *
 * 与后端一致的两条约束：
 *  - 不允许回退；
 *  - 已发布可以直接「开始」（不必先点「截止报名」），但已开始不能退回「已截止」。
 */
const TRANSITIONS = {
  0: [{ to: 1, label: '发布', type: 'primary' }],
  1: [
    { to: 2, label: '截止', type: 'warning' },
    { to: 3, label: '开始', type: 'success' }
  ],
  2: [{ to: 3, label: '开始', type: 'success' }],
  3: [{ to: 4, label: '结束', type: 'warning' }],
  4: [{ to: 5, label: '归档', type: 'info' }]
}

const transitionsOf = (row) => TRANSITIONS[Number(row.status)] || []

const transitioningId = ref(null)
const transitioningTo = ref(null)

const handleTransition = async (row, item) => {
  // 发布是不可逆的分水岭：学生从此可见、签到码自动生成，所以单独给一段更明确的提示
  const tip = Number(row.status) === 0
    ? `「${row.title}」发布后将对学生可见，并自动生成签到码。发布后不能退回草稿，确定发布吗？`
    : `确定将「${row.title}」变更为「${item.label}」状态吗？该操作不可撤销。`
  try {
    await ElMessageBox.confirm(tip, item.label, { type: 'warning', confirmButtonText: '确定' })
  } catch {
    return // 用户取消
  }

  transitioningId.value = row.id
  transitioningTo.value = item.to
  try {
    await changeLectureStatus(row.id, item.to)
    ElMessage.success(`已${item.label}`)
    await load()
  } catch (e) {
    // 典型失败：发布时开始时间已过（40001）、当前状态已被他人改变（11002）
    ElMessage.error(e?.message || '操作失败')
    await load() // 重新拉取，把可能已变化的真实状态同步回来
  } finally {
    transitioningId.value = null
    transitioningTo.value = null
  }
}

/* ---------------- 删除 ---------------- */

const handleDelete = async (row) => {
  try {
    await ElMessageBox.confirm(
      `删除后不可恢复，且只有草稿可以删除。确定删除「${row.title}」吗？`,
      '删除讲座',
      { type: 'warning', confirmButtonText: '确定删除', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  try {
    await deleteLecture(row.id)
    ElMessage.success('已删除')
    // 删掉当前页最后一条时回退一页，否则会停在一个空页上
    if (list.value.length === 1 && page.value > 1) page.value -= 1
    await load()
  } catch (e) {
    ElMessage.error(e?.message || '删除失败')
  }
}

/* ---------------- 报名（学生） ---------------- */

const handleApply = async (row) => {
  try {
    await ElMessageBox.confirm(
      `确认报名「${row.title}」吗？名额已满时将自动进入候补队列。`,
      '报名',
      { type: 'info', confirmButtonText: '确认报名' }
    )
  } catch {
    return
  }
  try {
    const data = await registerLecture(row.id)
    if (data?.status === 'WAITLISTED') {
      ElMessage.warning(`名额已满，已进入候补队列${data.queueNo ? `，队号 ${data.queueNo}` : ''}`)
    } else {
      ElMessage.success('报名成功，可在「我的报名」中查看')
    }
    // 列表 VO 不带「我是否已报名」，这里仅在本次会话内标记，避免同一页反复点
    appliedIds.value = new Set(appliedIds.value).add(String(row.id))
  } catch (e) {
    ElMessage.error(e?.message || '报名失败')
  }
}

/* ---------------- 新建 / 编辑 ---------------- */

const formVisible = ref(false)
const formMode = ref('create')
const editingLecture = ref(null)

const openCreate = () => {
  formMode.value = 'create'
  editingLecture.value = null
  formVisible.value = true
}

const openEdit = (row) => {
  formMode.value = 'edit'
  editingLecture.value = { ...row }
  formVisible.value = true
}

const onFormSuccess = () => {
  formVisible.value = false
  load()
}

/* ---------------- 工具 ---------------- */

/** 后端已统一输出 `yyyy-MM-dd HH:mm:ss`，这里只做「去掉秒」的展示级裁剪 */
const formatTime = (value) => (value ? String(value).replace('T', ' ').slice(0, 16) : '-')

onMounted(load)
</script>

<style scoped>
.page {
  padding: 16px;
}

.lecture-cell,
.time-cell {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.lecture-cell .title {
  font-weight: 500;
  color: #303133;
}

.sub {
  font-size: 12px;
  color: #909399;
}
</style>
