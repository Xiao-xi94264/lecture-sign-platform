<template>
  <div v-loading="loading" class="page">
    <!-- 错误态单独占一屏：不能因为详情查不到就把整页留白，用户会以为系统卡了 -->
    <el-card v-if="error" shadow="never">
      <el-result icon="warning" title="加载失败" :sub-title="errorText">
        <template #extra>
          <el-button type="primary" @click="load">重新加载</el-button>
          <el-button @click="goList">返回列表</el-button>
        </template>
      </el-result>
    </el-card>

    <template v-else-if="lecture">
      <el-card shadow="never">
        <div class="head">
          <el-button link type="primary" @click="goList">
            <el-icon><ArrowLeft /></el-icon>
            <span>返回列表</span>
          </el-button>

          <div class="head-actions">
            <template v-if="canOperateLecture">
              <el-button v-if="lecture.canEdit" @click="openEdit">
                <el-icon><Edit /></el-icon>
                <span>编辑</span>
              </el-button>
              <el-button
                v-for="item in transitions"
                :key="item.to"
                :type="item.type"
                :loading="transitioningTo === item.to"
                @click="handleTransition(item)"
              >{{ item.label }}</el-button>
              <el-button v-if="lecture.status === 0" type="danger" plain @click="handleDelete">
                <el-icon><Delete /></el-icon>
                <span>删除</span>
              </el-button>
            </template>
          </div>
        </div>

        <h2 class="title">{{ lecture.title }}</h2>
        <div class="sub-row">
          <StatusTag :status="lecture.status" kind="lecture" />
          <span class="sub">
            {{ lecture.speaker }}<template v-if="lecture.speakerTitle">（{{ lecture.speakerTitle }}）</template>
          </span>
        </div>

        <el-descriptions :column="2" border class="info">
          <el-descriptions-item label="分类">
            <el-tag :type="lecture.categoryId ? 'primary' : 'info'" size="small" effect="plain">
              {{ lecture.categoryName }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="主办方">{{ lecture.organizerName }}</el-descriptions-item>
          <el-descriptions-item label="地点">{{ lecture.location }}</el-descriptions-item>
          <el-descriptions-item label="开始时间">{{ formatTime(lecture.startTime) }}</el-descriptions-item>
          <el-descriptions-item label="结束时间">{{ formatTime(lecture.endTime) }}</el-descriptions-item>
          <el-descriptions-item label="名额">
            {{ lecture.capacity ? `${lecture.capacity} 人` : '不限' }}
          </el-descriptions-item>
          <el-descriptions-item label="报名状态">
            <el-tag :type="lecture.registrationOpen ? 'success' : 'info'" size="small" effect="light">
              {{ lecture.registrationOpen ? '报名开放中' : '未开放报名' }}
            </el-tag>
          </el-descriptions-item>

          <!-- 后端只在主办方本人 / 管理员请求时回填 signCode，其余角色拿到 null。
               所以这里的 v-if 只是"没权限就不显示"，不是权限本身 -->
          <el-descriptions-item v-if="lecture.signCode" label="签到码">
            <span class="sign-code">{{ lecture.signCode }}</span>
            <el-button link type="primary" @click="copySignCode">复制</el-button>
            <div class="sub">仅主办方与管理员可见，用于现场签到核销</div>
          </el-descriptions-item>

          <el-descriptions-item label="创建时间" :span="lecture.signCode ? 1 : 2">
            {{ formatTime(lecture.createTime) }}
          </el-descriptions-item>

          <el-descriptions-item label="简介" :span="2">
            <div class="description">{{ lecture.description || '暂无简介' }}</div>
          </el-descriptions-item>

          <el-descriptions-item v-if="lecture.coverUrl" label="封面" :span="2">
            <el-image :src="lecture.coverUrl" fit="cover" class="cover" />
          </el-descriptions-item>
        </el-descriptions>
      </el-card>

      <!-- 学生视角：报名 / 查看报名单 / 取消 -->
      <el-card v-if="isStudent" shadow="never" class="section">
        <template #header><span class="section-title">报名</span></template>

        <div v-if="myRegistration" class="apply-row">
          <StatusTag :status="myRegistration.status" kind="registration" />
          <span class="sub">报名时间：{{ formatTime(myRegistration.appliedAt) }}</span>
          <el-button link type="primary" @click="goMyRegistration">查看报名单</el-button>
          <el-button link type="danger" :loading="canceling" @click="handleCancelRegistration">
            取消报名
          </el-button>
        </div>

        <div v-else-if="lecture.registrationOpen" class="apply-row">
          <el-button type="primary" :loading="applying" @click="handleApply">立即报名</el-button>
          <span class="sub">名额已满时自动进入候补队列，有空位后按队号依次转正</span>
        </div>

        <div v-else class="sub">
          当前不可报名。只有「已发布」且未到开始时间的讲座开放报名，报名截止或讲座开始后不再接受报名。
        </div>
      </el-card>

      <!-- 主办方 / 管理员视角：直达签到核销（主办方）或报名与候补（管理员） -->
      <el-card v-if="canOperateLecture" shadow="never" class="section">
        <template #header><span class="section-title">报名与签到</span></template>
        <div class="apply-row">
          <el-button type="primary" plain @click="goManageRegistrations">
            {{ isAdmin ? '进入报名管理' : '开始签到' }}
          </el-button>
          <span class="sub">
            {{ isAdmin ? '查看报名名单、候补队列、审核与名额转正' : '看报名名单，现场核销签到、标记听讲、处理未签到' }}
          </span>
        </div>
      </el-card>

      <!-- 评价面板（lqk）：评价列表公开；提交表单仅本人报名单的学生视角展示 -->
      <FeedbackPanel
        :lecture-id="lecture.id"
        :registration-id="myRegistration?.id"
        :can-feedback="isStudent"
      />
    </template>

    <LectureForm
      v-model="formVisible"
      mode="edit"
      :lecture="lecture"
      @success="onFormSuccess"
    />
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import StatusTag from '@/components/StatusTag.vue'
import LectureForm from './LectureForm.vue'
import FeedbackPanel from '@/components/FeedbackPanel.vue'
import { canOperate, transitionsOf, transitionTip } from './rules'
import { changeLectureStatus, deleteLecture, getLectureDetail } from '@/api/lecture'
import { cancelRegistration, getMyRegistrations, registerLecture } from '@/api/registration'
import { useUserStore } from '@/stores/user'

/**
 * 讲座详情（owner: zjx）
 *
 * 一个页面服务三种身份，动作按身份分流：
 *  - 学生：看信息 + 报名 / 取消 / 跳自己的报名单；
 *  - 主办方（仅本人创建）与管理员：编辑、状态流转、删除草稿、进报名管理；
 *  - 其他主办方的讲座：只读，不出现任何操作按钮。
 *
 * 三处跨域契约必须与 lqk 保持一致，改动前先对一下：
 *  1. 学生是否已报名没有专门接口，用 `GET /registrations/mine?lectureId=` 反查，
 *     并且要排除 CANCELLED —— 取消掉的记录还在库里，不过滤会显示成"已报名"；
 *  2. 报名管理入口按角色分流：主办方跳 `/checkin?lectureId=xxx`（签到核销页，选中本场直接出名单），
 *     管理员跳 `/waitlist?lectureId=xxx`（报名与候补总表）；两个页面都按 query 参数自动选中讲座；
 *  3. 签到码由后端按角色裁剪，前端只判断 signCode 是否存在，不自己判断角色。
 */

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const id = computed(() => route.params.id)

const lecture = ref(null)
const loading = ref(false)
const error = ref(false)
const errorText = ref('')

const isStudent = computed(() => Number(userStore.roleCode) === 1)
const isAdmin = computed(() => Number(userStore.roleCode) === 3)
const canOperateLecture = computed(() =>
  canOperate(userStore.roleCode, userStore.userId, lecture.value)
)
const transitions = computed(() => transitionsOf(lecture.value?.status))

/** 学生自己的报名单（不含已取消），null 表示未报名 */
const myRegistration = ref(null)
const applying = ref(false)
const canceling = ref(false)

const load = async () => {
  if (!id.value) return
  loading.value = true
  error.value = false
  try {
    lecture.value = await getLectureDetail(id.value)
  } catch (e) {
    error.value = true
    errorText.value = e?.message || '讲座不存在或无权查看'
    lecture.value = null
  } finally {
    loading.value = false
  }
}

/**
 * 反查"我有没有报过这场讲座"。
 *
 * 拉 10 条而不是 1 条：取消后重新报名会留下多条记录，只取第一条可能拿到的是
 * 已取消的那条，界面就会错误地显示"未报名"并允许重复报名（后端会拒，但体验很差）。
 */
const loadMyRegistration = async () => {
  if (!isStudent.value || !id.value) {
    myRegistration.value = null
    return
  }
  try {
    const data = await getMyRegistrations({ lectureId: id.value, page: 1, pageSize: 10 })
    const records = data?.records || []
    myRegistration.value = records.find((r) => r.status !== 'CANCELLED') || null
  } catch {
    // 报名信息是附加信息，拉取失败不影响讲座主体内容的展示
    myRegistration.value = null
  }
}

const refresh = async () => {
  await load()
  await loadMyRegistration()
}

watch(
  id,
  (value) => {
    if (!value) return
    refresh()
  },
  { immediate: true }
)

/* ---------------- 状态流转 / 删除 ---------------- */

const transitioningTo = ref(null)

const handleTransition = async (item) => {
  const tip = transitionTip(lecture.value, item)
  try {
    await ElMessageBox.confirm(tip, item.label, { type: 'warning', confirmButtonText: '确定' })
  } catch {
    return
  }
  transitioningTo.value = item.to
  try {
    lecture.value = await changeLectureStatus(id.value, item.to)
    ElMessage.success(`已${item.label}`)
  } catch (e) {
    ElMessage.error(e?.message || '操作失败')
    await load() // 状态可能已被他人改动，重新拉一次拿到真实值
  } finally {
    transitioningTo.value = null
  }
}

const handleDelete = async () => {
  try {
    await ElMessageBox.confirm(
      `删除后不可恢复，且只有草稿可以删除。确定删除「${lecture.value.title}」吗？`,
      '删除讲座',
      { type: 'warning', confirmButtonText: '确定删除' }
    )
  } catch {
    return
  }
  try {
    await deleteLecture(id.value)
    ElMessage.success('已删除')
    goList()
  } catch (e) {
    ElMessage.error(e?.message || '删除失败')
  }
}

/* ---------------- 报名（学生） ---------------- */

const handleApply = async () => {
  try {
    await ElMessageBox.confirm(
      `确认报名「${lecture.value.title}」吗？名额已满时将自动进入候补队列。`,
      '报名',
      { type: 'info', confirmButtonText: '确认报名' }
    )
  } catch {
    return
  }
  applying.value = true
  try {
    // 返回体就是 RegistrationVO，直接拿来渲染，省掉一次"我的报名"回查
    const data = await registerLecture(id.value)
    myRegistration.value = data || null
    if (data?.status === 'WAITLISTED') {
      ElMessage.warning(`名额已满，已进入候补队列${data.queueNo ? `，队号 ${data.queueNo}` : ''}`)
    } else {
      ElMessage.success('报名成功')
    }
  } catch (e) {
    ElMessage.error(e?.message || '报名失败')
  } finally {
    applying.value = false
  }
}

const handleCancelRegistration = async () => {
  const tip = myRegistration.value?.status === 'WAITLISTED'
    ? '取消后将从候补队列中移除。确定取消吗？'
    : '取消后将释放名额，候补队首会自动转正。确定取消吗？'
  try {
    await ElMessageBox.confirm(tip, '取消报名', { type: 'warning', confirmButtonText: '确定取消' })
  } catch {
    return
  }
  canceling.value = true
  try {
    await cancelRegistration(myRegistration.value.id)
    ElMessage.success('已取消报名')
    myRegistration.value = null
  } catch (e) {
    ElMessage.error(e?.message || '取消失败')
    await loadMyRegistration()
  } finally {
    canceling.value = false
  }
}

/* ---------------- 编辑 ---------------- */

const formVisible = ref(false)
const openEdit = () => { formVisible.value = true }
const onFormSuccess = () => {
  formVisible.value = false
  refresh()
}

/* ---------------- 签到码 ---------------- */

const copySignCode = async () => {
  const code = lecture.value?.signCode
  if (!code) return
  try {
    await navigator.clipboard.writeText(code)
    ElMessage.success('签到码已复制')
  } catch {
    // 非 https / 非 localhost 环境下 clipboard API 不可用，提示手动复制即可
    ElMessage.warning('浏览器不允许自动复制，请手动选择签到码')
  }
}

/* ---------------- 导航 ---------------- */

const goList = () => router.push('/lectures')

/**
 * 报名管理入口按角色分流：
 *  - 主办方 → /checkin（签到核销页，选中本场后直接出名单，可核销/听讲/未签到取消/候补转正）；
 *    /waitlist 只对管理员开放（roles=[3]），主办方点过去会被守卫弹回首页，所以不能共用。
 *  - 管理员 → /waitlist（跨讲座的候补与报名总表）。
 */
const goManageRegistrations = () =>
  router.push({
    path: isAdmin.value ? '/waitlist' : '/checkin',
    query: { lectureId: id.value }
  })
const goMyRegistration = () => router.push(`/registrations/${myRegistration.value.id}`)

/** 后端统一 `yyyy-MM-dd HH:mm:ss`，展示层只裁到分钟 */
const formatTime = (value) => (value ? String(value).replace('T', ' ').slice(0, 16) : '-')
</script>

<style scoped>
.page {
  padding: 16px;
}

.head {
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.head-actions {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}

.title {
  margin: 16px 0 8px;
  font-size: 22px;
  font-weight: 600;
  color: #303133;
  line-height: 1.4;
}

.sub-row {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 16px;
}

.info {
  margin-top: 8px;
}

.description {
  white-space: pre-wrap;
  line-height: 1.7;
  color: #303133;
}

.cover {
  max-width: 320px;
  border-radius: 6px;
}

.sign-code {
  margin-right: 8px;
  font-family: 'JetBrains Mono', Consolas, monospace;
  font-size: 16px;
  font-weight: 600;
  letter-spacing: 2px;
  color: #303133;
}

.section {
  margin-top: 16px;
}

.section-title {
  font-weight: 600;
  color: #303133;
}

.apply-row {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}

.sub {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}
</style>
