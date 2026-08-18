import axios, {
  type AxiosInstance,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'

// 创建 Axios 实例
const request: AxiosInstance = axios.create({
  baseURL: '/admin-api',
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
 * Refresh token 在 localStorage 中的 key（与 Login.vue 写入保持一致）。
 */
const REFRESH_TOKEN_KEY = 'refreshToken'

/** Refresh 接口路径（相对 baseURL，与后端 /api/admin/refresh 对齐）。 */
const REFRESH_PATH = '/admin/refresh'

/**
 * 裸 Axios 实例：不挂任何拦截器，专用于 Refresh Token 续期请求。
 *
 * <p>必须独立于 {@code request} 实例，否则续期请求会：
 * <ol>
 *   <li>请求拦截器附带已过期的旧 token（白名单接口虽不校验，但不干净）</li>
 *   <li>响应拦截器在续期接口自身返回 1003 时递归触发续期 → 死循环</li>
 * </ol>
 */
const rawAxios: AxiosInstance = axios.create({
  baseURL: '/admin-api',
  timeout: 30000,
  headers: { 'Content-Type': 'application/json' },
})

/**
 * 续期并发去重：多个并发请求同时 token 失效时，只发一次 refresh 请求，
 * 其余请求 await 同一个 promise，避免雪崩。
 */
let refreshPromise: Promise<boolean> | null = null

/**
 * 用 refreshToken 换发新的 access token（静默续期）。
 *
 * <p>成功时同步更新 localStorage 的 token / refreshToken，返回 true；
 * 失败（无 refreshToken / 接口报错 / 业务失败）返回 false。
 */
function tryRefreshToken(): Promise<boolean> {
  if (refreshPromise) return refreshPromise
  refreshPromise = (async () => {
    const refreshToken = localStorage.getItem(REFRESH_TOKEN_KEY)
    if (!refreshToken) return false
    try {
      const resp = await rawAxios.post<{
        code: number
        data?: { token?: string; refreshToken?: string }
      }>(REFRESH_PATH, { refreshToken })
      const body = resp.data
      if (body.code === 0 && body.data?.token) {
        localStorage.setItem('token', body.data.token)
        if (body.data.refreshToken) {
          localStorage.setItem(REFRESH_TOKEN_KEY, body.data.refreshToken)
        }
        return true
      }
      return false
    } catch {
      return false
    } finally {
      refreshPromise = null
    }
  })()
  return refreshPromise
}

/** 是否 refresh 接口自身的请求（防止续期接口报错时递归续期）。 */
function isRefreshRequest(url: string | undefined): boolean {
  return !!url && url.includes(REFRESH_PATH)
}

/** 该请求是否已续期重放过一次（防止无限重放）。 */
function hasAuthRetried(config: { _authRetried?: boolean } | undefined): boolean {
  return !!config?._authRetried
}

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
  // 续期失败说明 refreshToken 也已失效，一并清理，避免残留脏数据
  localStorage.removeItem(REFRESH_TOKEN_KEY)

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

// ============ traceId 工具（P3-now 2026-08-15）============
/**
 * 生成 32 位 hex traceId（与后端 TraceFilter / SkillEngine 一致：UUID 去横线）。
 *
 * <p>每次请求都生成新 traceId（不跨请求复用），符合"traceId 是单请求锚点"语义。
 */
function generateTraceId(): string {
  // crypto.randomUUID 在所有现代浏览器和 Node 17+ 都可用；保留 fallback 防老环境
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID().replace(/-/g, '')
  }
  // fallback：Math.random 拼 hex（足够"日志锚点"用途，不需要密码学强度）
  return 'xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx'.replace(/x/g, () =>
    Math.floor(Math.random() * 16).toString(16),
  )
}

/**
 * 从 sessionStorage 读 traceId，读不到则现场生成。
 *
 * <p>sessionStorage 比 localStorage 干净：
 * <ul>
 *   <li>关闭浏览器 tab 自动清空，避免脏数据累积</li>
 *   <li>跨页面（路由切换）共享同一个 traceId，方便排查"用户在 A 页面点了什么跳到 B 页面报错"</li>
 *   <li>不污染关键数据（localStorage 已存 token / username / permissions）</li>
 * </ul>
 *
 * <p>隐私模式 / sessionStorage 不可用时（如隐私模式下 Safari 抛错）→ 现场生成 UUID，不持久化。
 */
function getOrCreateTraceId(): string {
  const KEY = 'generator_trace_id'
  try {
    const existing = sessionStorage.getItem(KEY)
    if (existing) return existing
    const fresh = generateTraceId()
    sessionStorage.setItem(KEY, fresh)
    return fresh
  } catch {
    // sessionStorage 不可用 → 现场生成，不持久化
    return generateTraceId()
  }
}

/**
 * 把响应里的 traceId 写回 sessionStorage（响应优先覆盖入站）。
 *
 * <p>当后端改写了 traceId（如异常路径可能重新生成），前端以响应为准。
 */
function syncTraceIdFromResponse(serverTraceId: string | null | undefined): void {
  if (!serverTraceId) return
  try {
    sessionStorage.setItem('generator_trace_id', serverTraceId)
  } catch {
    /* 隐私模式等不可用 → 静默忽略 */
  }
}

// ============ 请求拦截器：自动附加 Token + X-Trace-Id ============
request.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    const token = localStorage.getItem('token')
    if (token && config.headers) {
      config.headers.Authorization = `Bearer ${token}`
    }
    // [P3-now 2026-08-15] 每个请求自动带 X-Trace-Id，让后端日志可串联
    if (config.headers) {
      config.headers['X-Trace-Id'] = getOrCreateTraceId()
    }
    return config
  },
  (error) => Promise.reject(error),
)

// ============ 响应拦截器：统一处理业务错误码 + token 失效跳转 + traceId 回写 ============
request.interceptors.response.use(
  async (response: AxiosResponse) => {
    const body = response.data ?? {}
    const code = body.code as number | undefined
    const message = body.message as string | undefined
    const traceId = body.traceId as string | undefined

    // [P3-now 2026-08-15] 用响应里的 traceId 覆盖 sessionStorage（后端权威）
    syncTraceIdFromResponse(traceId)

    // 约定：code === 0 为成功（与后端 Result.success() 对齐）
    if (code === undefined || code === 0) {
      return body.data ?? response.data
    }

    // Token 失效 → 先尝试静默续期（refreshToken 换新 token），成功则重放原请求；
    // 续期失败才跳登录（不弹错误 toast，避免与登录提示叠加）
    if (TOKEN_INVALID_CODES.has(code)) {
      const config = response.config as InternalAxiosRequestConfig & {
        _authRetried?: boolean
      }
      if (!isRefreshRequest(config?.url) && !hasAuthRetried(config)) {
        const refreshed = await tryRefreshToken()
        if (refreshed) {
          // 重放原请求：请求拦截器会自动带上新 token
          return request({ ...config, _authRetried: true })
        }
      }
      handleAuthFailure(getCurrentPath())
      return Promise.reject(
        new Error(message || '登录已过期，请重新登录'),
      )
    }

    // 其他业务错误 → 弹 toast（带 traceId 方便用户报问题）+ 抛错
    const traceIdSuffix = traceId ? ` (traceId: ${traceId})` : ''
    ElMessage.error(`${message || '请求失败'}${traceIdSuffix}`)
    return Promise.reject(new Error(message || 'Error'))
  },
  async (error) => {
    // HTTP 层错误（如 401 / 网络异常 / 后端 500）
    const status = error.response?.status
    const backendMsg = error.response?.data?.message as string | undefined
    const backendTraceId = error.response?.data?.traceId as string | undefined

    // [P3-now 2026-08-15] 即便 HTTP 错误也要把响应里的 traceId 回写
    syncTraceIdFromResponse(backendTraceId)

    if (status === HTTP_UNAUTHORIZED) {
      const config = error.config as InternalAxiosRequestConfig & {
        _authRetried?: boolean
      }
      if (!isRefreshRequest(config?.url) && !hasAuthRetried(config)) {
        const refreshed = await tryRefreshToken()
        if (refreshed) {
          return request({ ...config, _authRetried: true })
        }
      }
      handleAuthFailure(getCurrentPath())
      return Promise.reject(new Error('登录已过期，请重新登录'))
    }

    // 错误 toast 也带 traceId，方便用户截图报问题时给客服
    const traceIdSuffix = backendTraceId ? ` (traceId: ${backendTraceId})` : ''
    ElMessage.error(`${backendMsg || error.message || '网络异常'}${traceIdSuffix}`)
    return Promise.reject(error)
  },
)

export default request