<template>
  <div>
    <el-card shadow="never" class="welcome">
      <div class="welcome-inner">
        <div>
          <h2 class="welcome-title">{{ greeting }}，{{ userStore.nickname }}</h2>
          <p class="welcome-sub">
            当前角色：<el-tag size="small" effect="plain">{{ userStore.roleName || '未知' }}</el-tag>
            <span class="text-muted" style="margin-left: 12px">LectureSignPlatform · 讲座签到与反馈平台</span>
          </p>
        </div>
        <el-button :loading="checking" @click="checkBackend">检查后端连接</el-button>
      </div>
      <el-alert
        v-if="healthResult"
        :type="healthResult.ok ? 'success' : 'error'"
        :closable="false"
        show-icon
        style="margin-top: 12px"
      >
        {{ healthResult.message }}
      </el-alert>
    </el-card>

    <el-row :gutter="16" style="margin-top: 16px">
      <el-col :span="8">
        <el-card shadow="never">
          <template #header>
            <span class="card-title">我的模块</span>
          </template>
          <el-descriptions :column="1" size="small" border>
            <el-descriptions-item label="业务域">{{ myDomain.title }}</el-descriptions-item>
            <el-descriptions-item label="后端包">{{ myDomain.pkg }}</el-descriptions-item>
            <el-descriptions-item label="前端目录">{{ myDomain.views }}</el-descriptions-item>
            <el-descriptions-item label="表">{{ myDomain.tables }}</el-descriptions-item>
          </el-descriptions>
        </el-card>
      </el-col>

      <el-col :span="8">
        <el-card shadow="never">
          <template #header>
            <span class="card-title">三人分工</span>
          </template>
          <div v-for="member in members" :key="member.name" class="member">
            <div class="member-line">
              <span class="member-name">{{ member.name }}</span>
              <el-tag size="small" type="info" effect="plain">{{ member.role }}</el-tag>
            </div>
            <p class="member-domain">{{ member.domain }}</p>
          </div>
        </el-card>
      </el-col>

      <el-col :span="8">
        <el-card shadow="never">
          <template #header>
            <span class="card-title">当前阶段</span>
          </template>
          <el-timeline>
            <el-timeline-item
              v-for="stage in stages"
              :key="stage.label"
              :type="stage.done ? 'success' : 'info'"
              :hollow="!stage.done"
            >
              {{ stage.label }}
            </el-timeline-item>
          </el-timeline>
          <p class="text-muted" style="font-size: 12px; margin: 0">
            骨架已就绪，接下来各自在自己的域里补 controller / service / mapper。
          </p>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup>
import { computed, ref } from 'vue'
import request from '@/api/request'
import { useUserStore } from '@/stores/user'

/**
 * 工作台（骨架演示页）。三个人登录后都能看到自己该在哪个目录写代码。
 * 这个页面不属于任何人的业务域，由 zjx 维护，可以直接改文案。
 */
const userStore = useUserStore()

const checking = ref(false)
const healthResult = ref(null)

const greeting = computed(() => {
  const hour = new Date().getHours()
  if (hour < 6) return '夜深了'
  if (hour < 12) return '早上好'
  if (hour < 14) return '中午好'
  if (hour < 18) return '下午好'
  return '晚上好'
})

const domainMap = {
  1: {
    title: '账号权限 + 讲座发布（流程起点）',
    pkg: 'auth / lecture / health',
    views: 'src/views/auth、src/views/lecture',
    tables: 'sys_user、sys_role、lecture'
  },
  2: {
    title: '报名 + 名额限流（并发核心）',
    pkg: 'registration',
    views: 'src/views/registration',
    tables: 'registration、status_log'
  },
  3: {
    title: '签到核销 + 评价 + 统计（流程终点）',
    pkg: 'checkin / feedback / stats',
    views: 'src/views/checkin、src/views/feedback、src/views/stats',
    tables: 'checkin_record、feedback'
  }
}

const myDomain = computed(() => domainMap[Number(userStore.roleCode)] || {
  title: '未分配（角色码缺失）',
  pkg: '-',
  views: '-',
  tables: '-'
})

const members = [
  { name: 'zjx（组长）', role: '负责人', domain: 'auth · lecture · health' },
  { name: 'lhg', role: '成员', domain: 'registration · 状态机' },
  { name: 'lqk', role: '成员', domain: 'checkin · feedback · stats' }
]

const stages = [
  { label: 'M0 仓库与骨架', done: true },
  { label: 'M1 建表与登录打通', done: false },
  { label: 'M2 主流程闭环', done: false },
  { label: 'M3 前端页面补齐', done: false },
  { label: 'M4 容器与 K8s', done: false },
  { label: 'M5 冻结答辩', done: false }
]

async function checkBackend() {
  checking.value = true
  healthResult.value = null
  try {
    const data = await request.get('/health')
    healthResult.value = {
      ok: data?.database === 'UP',
      message: `后端已连通（服务：${data?.service}，数据库：${data?.database}）`
    }
  } catch {
    healthResult.value = {
      ok: false,
      message: '后端未连通：确认 Spring Boot 已在 8080 启动，且数据库已建好'
    }
  } finally {
    checking.value = false
  }
}
</script>

<style scoped>
.welcome-inner {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.welcome-title {
  margin: 0 0 6px;
  font-size: 18px;
  font-weight: 500;
}

.welcome-sub {
  margin: 0;
  font-size: 13px;
  color: var(--el-text-color-regular);
}

.card-title {
  font-size: 14px;
  font-weight: 500;
}

.member {
  padding: 8px 0;
  border-bottom: 1px dashed var(--el-border-color-lighter);
}

.member:last-child {
  border-bottom: none;
}

.member-line {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.member-name {
  font-size: 13px;
  font-weight: 500;
}

.member-domain {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}
</style>
