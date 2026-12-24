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
            <span>{{ isOrganizer ? '发起讲座' : '新建讲座' }}</span>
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
        <!-- 讲座：标题可点进详情 + 主讲人 -->
        <template #lectureInfo="{ row }">
          <div class="lecture-cell">
            <el-link type="primary" :underline="false" class="title" @click="goDetail(row.id)">
              {{ row.title }}
            </el-link>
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

        <!-- 分类：字典表里的名字由后端补齐到 categoryName，未分类时后端已填「未分类」。
             用 plain 小标签而不是彩色，是因为分类没有语义色，上色会误导（红≠危险） -->
        <template #category="{ row }">
          <el-tag size="small" effect="light" class="cat-tag">
            {{ row.categoryName }}
          </el-tag>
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
          <template v-if="canOperateRow(row)">
            <el-button v-if="row.canEdit" link type="primary" @click="openEdit(row)">编辑</el-button>
            <el-button
              v-for="item in transitionsOf(row.status)"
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
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import SearchBar from '@/components/SearchBar.vue'
import PaginationTable from '@/components/PaginationTable.vue'
import StatusTag from '@/components/StatusTag.vue'
import LectureForm from './LectureForm.vue'
import { canOperate, transitionsOf, transitionTip } from './rules'
import { LECTURE_STATUS, changeLectureStatus, deleteLecture, getLectureList } from '@/api/lecture'
import { UNCATEGORIZED_ID, getCategoryList } from '@/api/category'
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
const router = useRouter()

const isStudent = computed(() => Number(userStore.roleCode) === 1)
/** 能新建讲座的角色：主办方与管理员（后端同样校验，这里只为不显示无用按钮） */
const canManage = computed(() => [2, 3].includes(Number(userStore.roleCode)))
/** 主办方视角：这一页其实是「我发的讲座」，按钮文案跟着用"发起讲座" */
const isOrganizer = computed(() => Number(userStore.roleCode) === 2)

/**
 * 能否操作某一行（编辑 / 流转 / 删除）。规则在 rules.js 里，与详情页共用一份，
 * 这里只做一次 store → 纯函数的参数绑定。
 */
const canOperateRow = (row) => canOperate(userStore.roleCode, userStore.userId, row)

/* ---------------- 查询条件 ---------------- */

/**
 * 分类字典。只有个位数行，全站共用一份，这里加载后同时供筛选下拉使用。
 *
 * 加载失败**不阻塞列表**：分类筛选是增强功能，拿不到分类时列表照常可用。
 * 若把失败当致命错误，一个字典接口抖动会让整个讲座页打不开。
 */
const categories = ref([])
const categoryOptions = computed(() => [
  ...categories.value.map((c) => ({ label: c.name, value: String(c.id) })),
  { label: '未分类', value: String(UNCATEGORIZED_ID) }
])

const loadCategories = async () => {
  try {
    categories.value = (await getCategoryList()) || []
  } catch {
    categories.value = []
  }
}

/**
 * 字段配置交给 SearchBar 渲染。
 * status 的 options 直接取 api/lecture.js 的 LECTURE_STATUS，避免在页面里再写一份
 * 「0 草稿 / 1 已发布」的字面量 —— 后端加状态时只改一个地方。
 *
 * 必须是 computed：分类选项来自接口，静态数组拿不到后到的数据。
 * SearchBar 内部用 props.fields 计算 visibleFields，computed 变化能正确触发重渲染。
 */
const searchFields = computed(() => [
  { key: 'keyword', label: '关键字', placeholder: '标题 / 主讲人 / 地点', width: '220px' },
  {
    key: 'status',
    label: '状态',
    type: 'select',
    width: '140px',
    options: Object.values(LECTURE_STATUS).map((s) => ({ label: s.label, value: s.code }))
  },
  {
    key: 'categoryId',
    label: '分类',
    type: 'select',
    width: '150px',
    options: categoryOptions.value
  },
  {
    key: 'startRange',
    label: '开始时间',
    type: 'daterange',
    // 后端 LectureQuery 收 startFrom / startTo 两个 LocalDate，由 SearchBar 统一拆
    rangeKeys: ['startFrom', 'startTo'],
    width: '260px'
  }
])

const columns = [
  { prop: 'title', label: '讲座', slot: 'lectureInfo', minWidth: 260 },
  { prop: 'startTime', label: '时间', slot: 'timeRange', width: 180 },
  { prop: 'categoryName', label: '分类', slot: 'category', width: 110 },
  { prop: 'location', label: '地点', minWidth: 130 },
  { prop: 'organizerName', label: '主办方', width: 110 },
  { prop: 'capacity', label: '名额', slot: 'capacity', width: 80, align: 'center' },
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

// 可流转目标表与提示文案统一放在 rules.js，详情页共用同一份，避免两页说法不一致
const transitioningId = ref(null)
const transitioningTo = ref(null)

const handleTransition = async (row, item) => {
  const tip = transitionTip(row, item)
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

const goDetail = (id) => router.push(`/lectures/${id}`)

/** 后端已统一输出 `yyyy-MM-dd HH:mm:ss`，这里只做「去掉秒」的展示级裁剪 */
const formatTime = (value) => (value ? String(value).replace('T', ' ').slice(0, 16) : '-')

onMounted(() => {
  // 并行发起：分类字典失败不影响列表，两个请求不需要串行等待
  loadCategories()
  load()
})
</script>

<style scoped>
.page {
  padding: 18px 20px 24px;
}

.lecture-cell,
.time-cell {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

/* 标题单行省略。讲座题目长短差得极大，不省略就会折成三四行，
   把整张表撑成"卡片流"，一屏只剩 6 行。
   省略号必须加在 el-link 的内层 span 上，加在外层 a 上不会生效 */
.lecture-cell .title {
  display: block;
  min-width: 0;
  font-weight: 500;
  color: var(--lsp-ink);
}

.lecture-cell .title :deep(.el-link__inner) {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.lecture-cell .title:hover {
  color: var(--el-color-primary);
}

.sub {
  font-size: 12px;
  line-height: 1.5;
  color: var(--lsp-ink-3);
}

/* 分类标签走中性色：分类本身没有语义（学术 ≠ 危险，就业 ≠ 成功），
   上主色会让一列全是彩块，把状态列真正的颜色对比冲淡 */
.cat-tag {
  --el-tag-bg-color: var(--lsp-surface-sunken);
  --el-tag-text-color: var(--lsp-ink-2);
  --el-tag-border-color: transparent;
}
</style>
