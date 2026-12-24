<template>
  <div class="home">
    <!-- ============ 学生端：极简三段式 ============ -->
    <template v-if="isStudent">
      <div class="hero hero--student">
        <div>
          <h1 class="hero-title">{{ greeting }}，{{ userStore.nickname }}</h1>
          <p class="hero-sub">今天想做什么？</p>
        </div>
      </div>

      <el-row :gutter="14" class="entry-row">
        <el-col v-for="entry in studentEntries" :key="entry.path" :xs="24" :sm="12" :lg="6">
          <div class="entry-card" @click="router.push(entry.path)">
            <el-icon class="entry-icon"><component :is="entry.icon" /></el-icon>
            <div class="entry-title">{{ entry.title }}</div>
            <div class="entry-desc">{{ entry.desc }}</div>
            <el-icon class="entry-arrow"><ArrowRight /></el-icon>
          </div>
        </el-col>
      </el-row>

      <el-card shadow="never" class="section">
        <template #header>
          <div class="card-head">
            <span class="card-title">我的报名</span>
            <el-button text type="primary" @click="router.push('/registrations')">全部记录</el-button>
          </div>
        </template>
        <EmptyState v-if="loadingReg" type="loading" />
        <EmptyState
          v-else-if="!myRegistrations.length"
          type="empty"
          description="还没有报名任何讲座，从「讲座列表」找一场开始吧"
        />
        <div v-else class="reg-list">
          <div v-for="item in myRegistrations" :key="item.id" class="reg-item">
            <div class="reg-main">
              <div class="reg-title" @click="router.push(`/lectures/${item.lectureId}`)">
                {{ item.lectureTitle }}
              </div>
              <div class="reg-meta">
                {{ item.lectureStartTime || '时间待定' }}
                <el-tag v-if="item.seatNo" size="small" effect="plain" style="margin-left: 8px">
                  座位 {{ item.seatNo }}
                </el-tag>
              </div>
            </div>
            <StatusTag :status="item.status" kind="registration" />
          </div>
        </div>
      </el-card>
    </template>

    <!-- ============ 教师端：工作台（待办 + 数据 + 快捷入口） ============ -->
    <template v-else-if="isTeacher">
      <div class="hero hero--teacher">
        <div>
          <h2 class="hero-title">{{ greeting }}，{{ userStore.nickname }}</h2>
          <p class="hero-sub">主办方工作台 · 发起讲座、开始签到、看我名下讲座的到场情况</p>
        </div>
        <el-button type="primary" :icon="Plus" @click="router.push('/lectures')">发起讲座</el-button>
      </div>

      <el-row :gutter="16" class="section">
        <el-col :xs="12" :sm="6">
          <StatCard title="我的讲座" :value="overviewValue('totalLectures')" suffix="场" />
        </el-col>
        <el-col :xs="12" :sm="6">
          <StatCard title="报名人数" :value="overviewValue('totalRegistrations')" suffix="人" />
        </el-col>
        <el-col :xs="12" :sm="6">
          <StatCard title="签到人数" :value="overviewValue('totalCheckins')" suffix="人" type="success" />
        </el-col>
        <el-col :xs="12" :sm="6">
          <StatCard title="平均到场率" :value="overviewValue('attendanceRate')" suffix="%" type="warning" />
        </el-col>
      </el-row>

      <el-card shadow="never" class="section">
        <template #header><span class="card-title">我要做的事</span></template>
        <div class="quick-grid">
          <div v-for="entry in teacherEntries" :key="entry.path" class="quick-item" @click="router.push(entry.path)">
            <el-icon class="quick-icon"><component :is="entry.icon" /></el-icon>
            <div>
              <div class="quick-title">{{ entry.title }}</div>
              <div class="quick-desc">{{ entry.desc }}</div>
            </div>
          </div>
        </div>
      </el-card>
    </template>

    <!-- ============ 管理员端：控制台（全局数据 + 管理入口） ============ -->
    <template v-else>
      <div class="hero hero--admin">
        <div>
          <h2 class="hero-title">管理控制台</h2>
          <p class="hero-sub">{{ greeting }}，{{ userStore.nickname }} · 全站用户、讲座、场地与统计</p>
        </div>
      </div>

      <el-row :gutter="12" class="section">
        <el-col :xs="12" :sm="8" :lg="4">
          <StatCard title="讲座总数" :value="overviewValue('totalLectures')" suffix="场" />
        </el-col>
        <el-col :xs="12" :sm="8" :lg="4">
          <StatCard title="报名总数" :value="overviewValue('totalRegistrations')" suffix="人" />
        </el-col>
        <el-col :xs="12" :sm="8" :lg="4">
          <StatCard title="签到总数" :value="overviewValue('totalCheckins')" suffix="人" type="success" />
        </el-col>
        <el-col :xs="12" :sm="8" :lg="4">
          <StatCard title="评价总数" :value="overviewValue('totalFeedbacks')" suffix="条" />
        </el-col>
        <el-col :xs="12" :sm="8" :lg="4">
          <StatCard title="到场率" :value="overviewValue('attendanceRate')" suffix="%" type="warning" />
        </el-col>
        <el-col :xs="12" :sm="8" :lg="4">
          <StatCard title="平均评分" :value="overviewValue('avgScore')" suffix="分" type="primary" />
        </el-col>
      </el-row>

      <el-row :gutter="16">
        <el-col :xs="24" :lg="16">
          <el-card shadow="never" class="section">
            <template #header><span class="card-title">管理入口</span></template>
            <div class="quick-grid">
              <div v-for="entry in adminEntries" :key="entry.path" class="quick-item" @click="router.push(entry.path)">
                <el-icon class="quick-icon"><component :is="entry.icon" /></el-icon>
                <div>
                  <div class="quick-title">{{ entry.title }}</div>
                  <div class="quick-desc">{{ entry.desc }}</div>
                </div>
              </div>
            </div>
          </el-card>
        </el-col>
        <el-col :xs="24" :lg="8">
          <el-card shadow="never" class="section">
            <template #header><span class="card-title">系统状态</span></template>
            <el-descriptions :column="1" size="small" border>
              <el-descriptions-item label="后端服务">
                <el-tag :type="health.ok ? 'success' : 'danger'" size="small" effect="plain">
                  {{ health.ok ? '正常' : '不可用' }}
                </el-tag>
              </el-descriptions-item>
              <el-descriptions-item label="数据库">{{ health.database || '未知' }}</el-descriptions-item>
              <el-descriptions-item label="当前账号">{{ userStore.nickname }}</el-descriptions-item>
              <el-descriptions-item label="角色">{{ userStore.roleName }}</el-descriptions-item>
            </el-descriptions>
          </el-card>
        </el-col>
      </el-row>
    </template>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import {
  ArrowRight,
  Calendar,
  Checked,
  DataAnalysis,
  Grid,
  OfficeBuilding,
  Plus,
  Search,
  Sort,
  Guide,
  ChatDotRound
} from '@element-plus/icons-vue'
import StatCard from '@/components/StatCard.vue'
import StatusTag from '@/components/StatusTag.vue'
import EmptyState from '@/components/EmptyState.vue'
import { useUserStore } from '@/stores/user'
import { getOverview } from '@/api/stats'
import { getMyRegistrations } from '@/api/registration'
import request from '@/api/request'

/**
 * 工作台。三端各一套布局（本次改造的重点之一）：
 *
 * - 学生：只回答一个问题"我现在要干什么"，三个大卡片入口 + 报名列表，去掉一切管理信息；
 * - 教师：数字先行（到场率是主办方最关心的），下面是常用操作；
 * - 管理员：全局指标 + 管理入口 + 系统状态，信息密度最高。
 *
 * 三种布局共用一个路由 /home，靠 roleCode 分支，避免为三端各维护一条路由和菜单。
 */
const router = useRouter()
const userStore = useUserStore()

const roleCode = computed(() => Number(userStore.roleCode))
const isStudent = computed(() => roleCode.value === 1)
const isTeacher = computed(() => roleCode.value === 2)

const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 11) return '早上好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const studentEntries = [
  { path: '/lectures', title: '找讲座', desc: '浏览进行中的讲座并报名', icon: Calendar },
  { path: '/seats', title: '选座位', desc: '自己挑座位，或让系统随机分配', icon: Grid },
  { path: '/feedbacks', title: '我的评价', desc: '我给讲座打过的分和写的评语', icon: ChatDotRound },
  { path: '/routes', title: '场地路线', desc: '怎么进场、去哪坐、洗手间在哪', icon: Guide }
]

/**
 * 主办方工作台的入口：发起讲座、开始签到、看自己讲座的到场率、看收到的评价、场地路线。
 * 场地管理/选座位/候补/按人检索都是管理员视角的功能，主办方点进去看到的也是全站数据，
 * 与他的职责无关，索性不给入口（后端这些接口对主办方仍是可用的，只是不再摆在他面前）。
 */
const teacherEntries = [
  { path: '/lectures', title: '发起讲座', desc: '新建讲座、改时间、发布或截止', icon: Calendar },
  { path: '/checkin', title: '开始签到', desc: '选讲座看名单，核销签到 / 标记听讲 / 处理未签到', icon: Checked },
  { path: '/stats', title: '我的讲座出勤', desc: '报名/签到/到场率，只看自己名下', icon: DataAnalysis },
  { path: '/feedbacks', title: '我的评价', desc: '听众对我名下讲座的评分与评语', icon: ChatDotRound },
  { path: '/routes', title: '场地路线', desc: '检查疏散与洗手间路线是否畅通', icon: Guide }
]

const adminEntries = [
  { path: '/lectures', title: '讲座管理', desc: '全站讲座与状态流转', icon: Calendar },
  { path: '/venues', title: '场地管理', desc: '25 个场地、容量与座位图', icon: OfficeBuilding },
  { path: '/stats', title: '数据统计', desc: '饼图/条形图的全局视图', icon: DataAnalysis },
  { path: '/feedbacks', title: '评价管理', desc: '全站评价内容与评分', icon: ChatDotRound },
  { path: '/query', title: '按人检索', desc: '学号查参加、工号查举办', icon: Search },
  { path: '/waitlist', title: '报名与候补', desc: '跨讲座的候补队列与报名总表', icon: Sort },
  { path: '/routes', title: '场地路线', desc: '安全进出与洗手间路线', icon: Guide }
]

const overview = reactive({
  totalLectures: 0,
  totalRegistrations: 0,
  totalCheckins: 0,
  totalFeedbacks: 0,
  attendanceRate: 0,
  avgScore: 0
})

const health = reactive({ ok: false, database: '' })
const myRegistrations = ref([])
const loadingReg = ref(false)
const overviewLoading = ref(true)
const overviewError = ref(false)

async function loadOverview() {
  overviewLoading.value = true
  overviewError.value = false
  try {
    const data = await getOverview({})
    if (data) Object.assign(overview, data)
  } catch {
    // 拦截器已提示；这里额外把卡片标成「加载失败」，
    // 避免和"真的是 0 条数据"混淆（百万级数据下曾经因为接口超时显示成一排 0）
    overviewError.value = true
  } finally {
    overviewLoading.value = false
  }
}

/** 统计卡片显示值：加载中/失败时不再回落到 0，避免误判成空库 */
function overviewValue(field, suffix = '') {
  if (overviewLoading.value) return '加载中'
  if (overviewError.value) return '加载失败'
  return `${overview[field] ?? 0}${suffix}`
}

async function loadMyRegistrations() {
  loadingReg.value = true
  try {
    const page = await getMyRegistrations({ pageNum: 1, pageSize: 5 })
    myRegistrations.value = page.records || []
  } finally {
    loadingReg.value = false
  }
}

/** 只有管理员看系统状态，学生/教师不暴露后端细节 */
async function checkHealth() {
  try {
    const data = await request.get('/health')
    health.ok = true
    health.database = data?.database || ''
  } catch {
    health.ok = false
  }
}

onMounted(() => {
  if (isStudent.value) {
    loadMyRegistrations()
  } else {
    loadOverview()
  }
  if (roleCode.value === 3) {
    checkHealth()
  }
})
</script>

<style scoped>
/* 页头不铺色块，只留一条底边线。
   上一版是 16px 圆角的渐变横幅，占掉首屏近五分之一，是三端里最像
   "模板套出来的"一块；改成白底大标题 + 细线，注意力直接落到下面的数据 */
.hero {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 0 2px 14px;
  margin-bottom: 18px;
  border-bottom: 1px solid var(--lsp-divider);
}

.hero--student,
.hero--teacher,
.hero--admin {
  background: none;
  border: none;
  border-bottom: 1px solid var(--lsp-divider);
  border-radius: 0;
  color: var(--lsp-ink);
}

.hero--admin .hero-sub {
  color: var(--lsp-ink-3);
}

.hero-title {
  margin: 0 0 4px;
  font-size: 20px;
  font-weight: 600;
  letter-spacing: -0.01em;
}

.hero-sub {
  margin: 0;
  font-size: 12.5px;
  line-height: 1.6;
  color: var(--lsp-ink-3);
}

.section {
  margin-bottom: 16px;
}

.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.card-title {
  font-size: 14px;
  font-weight: 600;
}

/* ---------- 学生端入口卡片：整块可点，靠边框换色给出反馈 ---------- */
.entry-row {
  margin-bottom: 4px;
}

/* 不再"上浮 3px + 蓝色投影"：那是最典型的模板动效。
   改成边框加深 + 1px 阴影，鼠标移上去有反应，但不跳 */
.entry-card {
  position: relative;
  background: #ffffff;
  border: 1px solid var(--lsp-border);
  border-radius: 8px;
  padding: 18px 18px 16px;
  margin-bottom: 14px;
  cursor: pointer;
  transition: border-color 0.16s, box-shadow 0.16s;
}

.entry-card:hover {
  border-color: var(--el-color-primary-light-5);
  box-shadow: var(--lsp-shadow-hover);
}

/* 图标放进一个浅色方块里，位置固定，卡片之间的视觉重量才对齐 */
.entry-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 34px;
  height: 34px;
  margin-bottom: 12px;
  border-radius: 8px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 18px;
}

.entry-title {
  font-size: 15px;
  font-weight: 600;
  margin-bottom: 4px;
  color: var(--lsp-ink);
}

.entry-desc {
  font-size: 12.5px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}

.entry-arrow {
  position: absolute;
  right: 16px;
  bottom: 16px;
  color: var(--el-color-primary-light-5);
  transition: color 0.16s, transform 0.16s;
}

.entry-card:hover .entry-arrow {
  color: var(--el-color-primary);
  transform: translateX(2px);
}

/* ---------- 教师/管理员快捷入口 ---------- */
.quick-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(220px, 1fr));
  gap: 12px;
}

.quick-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 11px 13px;
  border-radius: 6px;
  border: 1px solid var(--lsp-border);
  cursor: pointer;
  transition: background 0.16s, border-color 0.16s;
}

.quick-item:hover {
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary-light-7);
}

.quick-icon {
  font-size: 18px;
  color: var(--el-color-primary);
  margin-top: 2px;
}

.quick-title {
  font-size: 14px;
  font-weight: 500;
}

.quick-desc {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/* ---------- 学生报名列表 ---------- */
.reg-list {
  display: flex;
  flex-direction: column;
}

.reg-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 11px 0;
  border-bottom: 1px solid var(--lsp-divider);
}

.reg-item:last-child {
  border-bottom: none;
}

.reg-title {
  font-size: 15px;
  font-weight: 500;
  cursor: pointer;
}

.reg-title:hover {
  color: var(--el-color-primary);
}

.reg-meta {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  margin-top: 2px;
}
</style>
