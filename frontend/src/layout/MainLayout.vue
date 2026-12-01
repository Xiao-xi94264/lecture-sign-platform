<template>
  <el-container class="layout">
    <el-aside :width="appStore.sidebarCollapsed ? '64px' : '216px'" class="aside">
      <div class="logo">
        <span class="logo-mark">LSP</span>
        <span v-show="!appStore.sidebarCollapsed" class="logo-text">讲座签到平台</span>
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
      <el-header class="header">
        <div class="header-left">
          <el-button text @click="appStore.toggleSidebar()">
            <el-icon><Fold v-if="!appStore.sidebarCollapsed" /><Expand v-else /></el-icon>
          </el-button>
          <el-breadcrumb separator="/">
            <el-breadcrumb-item :to="{ path: '/home' }">首页</el-breadcrumb-item>
            <el-breadcrumb-item v-if="currentTitle">{{ currentTitle }}</el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="header-right">
          <el-tag size="small" type="info" effect="plain">{{ userStore.roleName || '未登录' }}</el-tag>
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

      <el-main class="main">
        <router-view v-slot="{ Component }">
          <component :is="Component" />
        </router-view>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup>
import { computed } from 'vue'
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

const currentTitle = computed(() => route.meta?.title || '')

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
      title: meta.title,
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
  background: #ffffff;
  border-right: 1px solid var(--el-border-color-light);
  transition: width 0.2s;
  overflow-x: hidden;
}

.logo {
  display: flex;
  align-items: center;
  gap: 10px;
  height: 56px;
  padding: 0 16px;
  border-bottom: 1px solid var(--el-border-color-lighter);
  white-space: nowrap;
}

.logo-mark {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 32px;
  height: 32px;
  border-radius: 8px;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 12px;
  font-weight: 500;
  flex-shrink: 0;
}

.logo-text {
  font-size: 14px;
  font-weight: 500;
}

.menu {
  border-right: none;
}

.header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 56px;
  padding: 0 16px;
  background: #ffffff;
  border-bottom: 1px solid var(--el-border-color-light);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 12px;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 12px;
}

.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  cursor: pointer;
  font-size: 14px;
}

.main {
  padding: 16px;
  background: #f5f7fa;
  overflow-y: auto;
}
</style>
