import axios from 'axios'
import { ElMessage } from 'element-plus'
import { getToken, clearAuthStorage } from '@/utils/auth'

/**
 * 全项目唯一的 axios 实例。<b>本文件由 zjx 独占维护。</b>
 *
 * <p>后端所有接口都返回 {@code Result{code, msg, data}}，这里把壳剥掉，
 * 业务代码里 {@code await getLectureList()} 拿到的直接就是 {@code data}，
 * 不用每处都写 {@code res.data.data}。</p>
 *
 * <p>失败处理统一在这里做，业务代码里不要重复写 try/catch + ElMessage.error，
 * 只在需要额外分支（比如"名额已满自动转候补"）时才 catch。</p>
 */

export const SUCCESS_CODE = 0

/**
 * 这几个码表示登录态失效，需要踢回登录页。
 * 40003 未登录（没带 token），10003 凭证无效（token 过期/被篡改）——
 * 两者对前端处理方式相同，但后端把语义分开了，这里两个都要收。
 * 改动本数组必须同步后端 JwtInterceptor 抛出的码。
 */
export const UNAUTHORIZED_CODES = [40003, 10003, 401]

const request = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  // 百万级数据下统计类接口冷查询要 8~20 秒（Redis 未命中时），15 秒会让首页直接超时并显示成 0。
  // 超时放宽到 60 秒；接口本身已加缓存与预热，常态是毫秒级返回。
  timeout: 60000,
  headers: {
    'Content-Type': 'application/json;charset=utf-8'
  }
})

request.interceptors.request.use(
  (config) => {
    const token = getToken()
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  (error) => Promise.reject(error)
)

// 防止并发请求同时 401 时连续弹多次提示、连续跳转多次
let redirecting = false

async function redirectToLogin() {
  if (redirecting) return
  redirecting = true
  clearAuthStorage()
  ElMessage.warning('登录已失效，请重新登录')
  // 动态导入，避免 request.js 与 router 形成循环依赖
  const { default: router } = await import('@/router')
  const current = router.currentRoute.value
  await router.replace({
    path: '/login',
    query: current.fullPath && current.fullPath !== '/login' ? { redirect: current.fullPath } : {}
  })
  redirecting = false
}

request.interceptors.response.use(
  (response) => {
    const body = response.data
    // 非 Result 结构（文件流等）原样返回
    if (!body || typeof body.code === 'undefined') {
      return body
    }
    if (body.code === SUCCESS_CODE) {
      return body.data
    }
    if (UNAUTHORIZED_CODES.includes(body.code)) {
      redirectToLogin()
      return Promise.reject(new Error(body.msg || '登录已失效'))
    }
    ElMessage.error(body.msg || '请求失败')
    return Promise.reject(new Error(body.msg || '请求失败'))
  },
  (error) => {
    const status = error.response?.status
    // 401 才是登录态失效，踢回登录页；403 是已登录但角色不够，
    // 踢登录页会把用户搞懵（重登仍是 403），这里只提示无权限。
    if (status === 401) {
      redirectToLogin()
      return Promise.reject(error)
    }
    if (status === 403) {
      ElMessage.error('当前账号没有操作权限（403），如需开通请联系管理员')
      return Promise.reject(error)
    }
    let msg = '网络异常，请确认后端服务已启动（http://127.0.0.1:8080）'
    if (error.code === 'ECONNABORTED') {
      msg = '请求超时，请稍后重试'
    } else if (status === 404) {
      msg = '接口不存在，后端可能还没实现'
    } else if (status >= 500) {
      msg = '服务器异常，请查看后端控制台日志'
    } else if (error.response?.data?.msg) {
      msg = error.response.data.msg
    }
    ElMessage.error(msg)
    return Promise.reject(error)
  }
)

export default request
