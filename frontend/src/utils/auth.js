/**
 * Token 读写工具。
 *
 * <p>为什么单独抽一层，而不是直接在 store 里存取？</p>
 * <p>因为 axios 拦截器和 store 都要用 token。如果拦截器去 import store，
 * 会形成 {@code request.js → stores/user.js → api/auth.js → request.js} 的循环依赖，
 * Pinia 还没初始化就被调用，报 {@code getActivePinia was called with no active Pinia}。
 * 抽成独立的 localStorage 工具后，两边都只是读一个字符串，没有依赖关系。</p>
 */

const TOKEN_KEY = 'lsp_token'
const USER_INFO_KEY = 'lsp_user_info'

export function getToken() {
  return localStorage.getItem(TOKEN_KEY) || ''
}

export function setToken(token) {
  if (token) {
    localStorage.setItem(TOKEN_KEY, token)
  }
}

export function removeToken() {
  localStorage.removeItem(TOKEN_KEY)
}

export function getStoredUserInfo() {
  const raw = localStorage.getItem(USER_INFO_KEY)
  if (!raw) return null
  try {
    return JSON.parse(raw)
  } catch {
    return null
  }
}

export function setStoredUserInfo(info) {
  if (info) {
    localStorage.setItem(USER_INFO_KEY, JSON.stringify(info))
  }
}

export function clearAuthStorage() {
  localStorage.removeItem(TOKEN_KEY)
  localStorage.removeItem(USER_INFO_KEY)
}
