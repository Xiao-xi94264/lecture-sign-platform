<template>
  <el-container class="layout lsp-layout">
    <el-aside :width="appStore.sidebarCollapsed ? '64px' : '216px'" class="aside lsp-aside">
      <div class="logo">
        <span class="logo-mark">LSP</span>
        <span v-show="!appStore.sidebarCollapsed" class="logo-text">{{ portalName }}</span>
      </div>

      <el-menu
        :default-active="activeMenu"
        :collapse="appStore.sidebarCollapsed"
        :collapse-transition="false"
        router
        class="menu"
      >
        <template v-for="group in menuGroups" :key="group.name">
          <el-menu-item-group :title="group.name">
            <el-menu-item v-for="item in group.items" :key="item.path" :index="item.path">
              <el-icon><component :is="item.icon || 'Document'" /></el-icon>
              <template #title>{{ item.title }}</template>
            </el-menu-item>
          </el-menu-item-group>
        </template>
      </el-menu>
    </el-aside>

    <el-container>
      <el-header class="header lsp-header">
        <div class="header-left">
          <el-button text @click="appStore.toggleSidebar()">
            <el-icon><Fold v-if="!appStore.sidebarCollapsed" /><Expand v-else /></el-icon>
          </el-button>
          <el-breadcrumb separator="/">
            <el-breadcrumb-item :to="{ path: '/home' }">{{ homeLabel }}</el-breadcrumb-item>
            <el-breadcrumb-item v-if="currentTitle">{{ currentTitle }}</el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="header-right">
          <el-tag size="small" :type="roleTagType" effect="light" class="role-badge">{{ userStore.roleName || '未登录' }}</el-tag>
          <el-dropdown @command="onCommand">
            <span class="user-trigger">
              {{ userStore.nickname }}
              <el-icon><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <el-main class="main lsp-main">
        <router-view v-slot="{ Component }">
          <component :is="Component" />
        </router-view>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed, onBeforeUnmount, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessageBox } from 'element-plus'
import { useAppStore } from '@/stores/app'
import { useUserStore } from '@/stores/user'

/**
 * 主布局。<b>本文件由 zjx 独占维护。</b>
 *
 * 侧边栏菜单不是写死的，而是从 router/index.js 的路由表自动生成：
 * 遍历 MainLayout 的 children，取 meta.title 和 meta.group，
 * 按 meta.roles 过滤当前角色。
 *
 * 所以<b>加页面时只需要在 router/modules/你的域.js 里加一项路由，
 * 菜单会自动出现，不需要改这个文件</b>。这也是避免三人同时改布局文件的唯一办法。
 */
const route = useRoute()
const router = useRouter()
const appStore = useAppStore()
const userStore = useUserStore()

const activeMenu = computed(() => route.path)

const currentTitle = computed(() => {
  const meta = route.meta || {}
  // 与侧边栏同一套规则：主办方的讲座列表叫「我的讲座」，面包屑不能还写「讲座列表」
  return meta.titleByRole?.[Number(userStore.roleCode)] || meta.title || ''
})

/**
 * 三端视觉分流（本次新增）。
 *
 * <p>角色码 → body 上的类名，CSS 变量（主色、侧栏底色、卡片圆角、间距）
 * 全部在 styles/role-theme.css 里定义。类挂在 body 上而不是 layout 上，
 * 是因为 Element Plus 的弹窗、下拉、Message 都会 teleport 到 body，
 * 挂在 layout 里它们读不到变量，会出现"页面是紫色、弹窗还是蓝色"。</p>
 */
const ROLE_CLASS = { 1: 'role-student', 2: 'role-teacher', 3: 'role-admin' }

const roleClass = computed(() => ROLE_CLASS[Number(userStore.roleCode)] || 'role-teacher')

/** 侧栏标题：三端用不同的口径，进门第一眼就能区分自己是谁 */
const portalName = computed(() => {
  const code = Number(userStore.roleCode)
  if (code === 3) return '管理控制台'
  if (code === 2) return '主办方工作台'
  return '讲座助手'
})

const homeLabel = computed(() => (Number(userStore.roleCode) === 3 ? '控制台' : '首页'))

/** 角色标签配色：管理员深紫、教师青绿、学生浅蓝，与主题色一致 */
const roleTagType = computed(() => {
  const code = Number(userStore.roleCode)
  if (code === 3) return 'danger'
  if (code === 2) return 'success'
  return 'primary'
})

function syncRoleClass(cls) {
  const body = document.body
  Object.values(ROLE_CLASS).forEach((name) => body.classList.remove(name))
  if (cls) {
    body.classList.add(cls)
  }
}

watch(roleClass, (cls) => syncRoleClass(cls), { immediate: true })

onBeforeUnmount(() => syncRoleClass(null))

/** 从路由表推导菜单：按 meta.group 分组，按 meta.roles 过滤 */
const menuGroups = computed(() => {
  const layoutRoute = router.options.routes.find((r) => r.path === '/')
  const children = layoutRoute?.children || []
  const roleCode = Number(userStore.roleCode)

  const groupMap = new Map()
  children.forEach((child) => {
    const meta = child.meta || {}
    if (!meta.title || meta.hidden) return
    if (meta.roles && meta.roles.length && !meta.roles.includes(roleCode)) return

    const groupName = meta.group || '其他'
    if (!groupMap.has(groupName)) groupMap.set(groupName, [])
    groupMap.get(groupName).push({
      path: `/${String(child.path).replace(/^\//, '')}`,
      // meta.titleByRole 用于同一页面在不同角色下叫不同名字：
      // 讲座列表对管理员是"全站讲座"，对主办方其实是"我发的讲座"，标题写清楚能少一半困惑。
      title: meta.titleByRole?.[roleCode] || meta.title,
      icon: meta.icon
    })
  })

  return [...groupMap.entries()].map(([name, items]) => ({ name, items }))
})

async function onCommand(command) {
  if (command !== 'logout') return
  try {
    await ElMessageBox.confirm('确定要退出登录吗？', '提示', { type: 'warning' })
  } catch {
    return
  }
  await userStore.logout()
  router.replace('/login')
}
</script>

<style scoped>
.layout {
  height: 100vh;
}

.aside {
  transition: width 0.2s;
  overflow-x: hidden;
}

/* logo 区与顶栏同高（58px），左侧对齐菜单文字的缩进（16px），
   这样"LSP"方块和下面第一个菜单图标的左边缘是同一条竖线 */
.logo {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 58px;
  padding: 0 16px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  white-space: nowrap;
}

.logo-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border-radius: 6px;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.06em;
  flex-shrink: 0;
}

.logo-text {
  font-size: 13.5px;
  font-weight: 600;
  letter-spacing: 0.01em;
  overflow: hidden;
  text-overflow: ellipsis;
}

.menu {
  border-right: none;
  padding-top: 6px;
}

/* 顶栏：58px，纯白 + 1px 底边，不用阴影。
   阴影是"浮起的卡片"语言，顶栏是固定的框架，不该浮起来 */
.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 58px;
  padding: 0 20px 0 12px;
  background: #fff;
  border-bottom: 1px solid var(--lsp-divider);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

/* 角色徽标：浅灰底 + 深字，不走 Element 的语义色。
   三端各一个颜色（粉/绿/蓝）会把顶栏变成三个色块，而"我是谁"只需要确认，
   真正的身份区分已经由侧栏底色完成了 */
.role-badge {
  height: 22px;
  padding: 0 8px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 500;
  --el-tag-bg-color: #f1f3f0;
  --el-tag-text-color: #4a5450;
  --el-tag-border-color: transparent;
}

/* 用户名做成胶囊按钮：悬停有底、点击展开，形状暗示"可点" */
.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  height: 30px;
  padding: 0 9px 0 11px;
  border-radius: 6px;
  cursor: pointer;
  font-size: 13.5px;
  color: var(--lsp-ink);
  transition: background 0.15s;
}

.user-trigger:hover {
  background: var(--el-fill-color-light);
}

.user-trigger .el-icon {
  font-size: 12px;
  color: var(--lsp-ink-3);
}

.main {
  overflow-y: auto;
}
</style>
