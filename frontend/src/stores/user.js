import { defineStore } from 'pinia'
import {
  getToken,
  setToken,
  getStoredUserInfo,
  setStoredUserInfo,
  clearAuthStorage
} from '@/utils/auth'
import * as authApi from '@/api/auth'

/**
 * 当前登录用户。<b>本文件由 zjx 独占维护。</b>
 *
 * <p>token 不放在 pinia 的 persist 里，而是直接存 localStorage（见 utils/auth.js），
 * 原因是 axios 拦截器要在 pinia 初始化之前就能读到 token。
 * 这里 state 初始化时主动读一次，保证刷新页面后仍是登录态。</p>
 */
export const useUserStore = defineStore('user', {
  state: () => ({
    token: getToken(),
    userInfo: getStoredUserInfo()
  }),

  getters: {
    isLogin: (state) => Boolean(state.token),
    /** 角色码：1 学生 / 2 主办方 / 3 管理员，与后端 Role 枚举一致 */
    roleCode: (state) => state.userInfo?.roleCode ?? null,
    roleName: (state) => state.userInfo?.roleName ?? '',
    nickname: (state) => state.userInfo?.realName || state.userInfo?.username || '未登录',
    userId: (state) => state.userInfo?.id ?? null
  },

  actions: {
    /** 登录：成功后将 token 与用户信息写入 state 和 localStorage */
    async login(payload) {
      const data = await authApi.login(payload)
      if (!data?.token) {
        throw new Error('登录响应缺少 token，检查后端 /auth/login 返回结构')
      }
      this.token = data.token
      this.userInfo = data.userInfo || null
      setToken(data.token)
      setStoredUserInfo(this.userInfo)
      return data
    },

    /** 拉取当前用户信息，用于刷新页面后同步角色与昵称 */
    async fetchCurrentUser() {
      const data = await authApi.getCurrentUser()
      this.userInfo = data
      setStoredUserInfo(data)
      return data
    },

    /** 只清本地登录态，不发请求（拦截器 401 时用） */
    resetAuth() {
      this.token = ''
      this.userInfo = null
      clearAuthStorage()
    },

    /** 主动退出：先通知后端，无论成功失败都清本地 */
    async logout() {
      try {
        await authApi.logout()
      } catch {
        // 后端不可用时也要能退出，忽略异常
      } finally {
        this.resetAuth()
      }
    }
  }
})
