import { defineStore } from 'pinia'

/**
 * 全局界面状态（侧边栏折叠等）。与业务无关，任何页面都可以用。
 * 用 persist 记住折叠状态，刷新后保持原样。
 */
export const useAppStore = defineStore('app', {
  state: () => ({
    sidebarCollapsed: false
  }),

  actions: {
    toggleSidebar() {
      this.sidebarCollapsed = !this.sidebarCollapsed
    }
  },

  persist: {
    key: 'lsp_app',
    storage: localStorage,
    pick: ['sidebarCollapsed']
  }
})
