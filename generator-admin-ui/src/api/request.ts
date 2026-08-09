import axios, {
  type AxiosInstance,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'

// 创建 Axios 实例
const request: AxiosInstance = axios.create({
  baseURL: '/api',
  timeout: 30000,
  headers: {
    'Content-Type': 'application/json',
  },
})

/**
 * Token 失效业务码集合（与后端 {@code ResultCode} 对齐）。
 *
 * <ul>
 *   <li>1001 UNAUTHORIZED — 未登录或登录已过期（{@code AuthInterceptor} 抛出）</li>
 *   <li>1002 TOKEN_INVALID — Token 无效（JwtUtil 解析失败）</li>
 *   <li>1003 TOKEN_EXPIRED — Token 已过期（JwtUtil 解析时过期）</li>
 * </ul>
 */
const TOKEN_INVALID_CODES: ReadonlySet<number> = new Set([1001, 1002, 1003])

/** HTTP 401 也视作 token 失效（兜底部分非 BizException 路径）。 */
const HTTP_UNAUTHORIZED = 401

/**
 * 防并发标志位：多个并发请求同时拿到 1003 时，保证只跳一次 / 只弹一次。
 */
let isRedirectingToLogin = false

/**
 * 当前路由路径（用于登录后回跳）。若 router 未就绪则返回 null。
 */
function getCurrentPath(): string {
  try {
    return router.currentRoute.value?.fullPath ?? ''
  } catch {
    return ''
  }
}

/**
 * 统一的 token 失效处理：清本地状态 → 跳登录页。
 *
 * <p>幂等保护：第二次调用直接 no-op。
 *
 * <p>注意：清理逻辑与 Layout.vue 中的 handleLogout 保持一致（token / adminName /
 * admin_permissions / admin_me），避免半登录态导致的菜单 / 权限错乱。
 *
 * @param from 当前所在路径（用于登录后 redirect 回跳）
 */
function handleAuthFailure(from: string): void {
  if (isRedirectingToLogin) return
  if (from === '/login') return // 已在登录页，避免循环

  isRedirectingToLogin = true

  // 清理与 handleLogout 一致
  localStorage.removeItem('token')
  localStorage.removeItem('adminName')
  localStorage.removeItem('admin_permissions')
  localStorage.removeItem('admin_me')

  // 跳转登录页（保留来源路径，登录后回跳）
  const redirect =
    from && from !== '/' && !from.startsWith('/login')
      ? `?redirect=${encodeURIComponent(from)}`
      : ''
  router
    .push(`/login${redirect}`)
    .catch(() => {
      /* 重复跳同一路由会被 vue-router 拒绝，无害 */
    })

  // 给一帧延迟后再放行标志位，让极端并发场景只触发一次
  setTimeout(() => {
    isRedirectingToLogin = false
  }, 500)
}

// ============ 请求拦截器：自动附加 Token ============
request.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    const token = localStorage.getItem('token')
    if (token && config.headers) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  (error) => Promise.reject(error),
)

// ============ 响应拦截器：统一处理业务错误码 + token 失效跳转 ============
request.interceptors.response.use(
  (response: AxiosResponse) => {
    const body = response.data ?? {}
    const code = body.code as number | undefined
    const message = body.message as string | undefined

    // 约定：code === 0 为成功（与后端 Result.success() 对齐）
    if (code === undefined || code === 0) {
      return body.data ?? response.data
    }

    // Token 失效 → 静默跳登录（不弹错误 toast，避免与登录提示叠加）
    if (TOKEN_INVALID_CODES.has(code)) {
      handleAuthFailure(getCurrentPath())
      return Promise.reject(
        new Error(message || '登录已过期，请重新登录'),
      )
    }

    // 其他业务错误 → 弹 toast + 抛错
    ElMessage.error(message || '请求失败')
    return Promise.reject(new Error(message || 'Error'))
  },
  (error) => {
    // HTTP 层错误（如 401 / 网络异常 / 后端 500）
    const status = error.response?.status
    const backendMsg = error.response?.data?.message as string | undefined

    if (status === HTTP_UNAUTHORIZED) {
      handleAuthFailure(getCurrentPath())
      return Promise.reject(new Error('登录已过期，请重新登录'))
    }

    ElMessage.error(backendMsg || error.message || '网络异常')
    return Promise.reject(error)
  },
)

export default request