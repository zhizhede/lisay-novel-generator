import axios, {
  type AxiosInstance,
  type AxiosResponse,
  type InternalAxiosRequestConfig,
} from 'axios'
import { ElMessage } from 'element-plus'
import router from '@/router'
import { useUserStore } from '@/stores/user'
import { usePermissionStore } from '@/stores/permission'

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
 * 防止并发请求触发多次跳转 / 多次 toast 的模块级标志位。
 *
 * <p>典型场景：同时打开两个页面、第一个页面在请求中 token 过期，后续多个并发请求
 * 都会拿到 1003，标志位保证只跳转一次并只弹一次提示。
 */
let isRedirectingToLogin = false

// ============ guest_id 工具（匿名设备身份）============
/**
 * 读取或生成持久化的设备级 guest_id。
 *
 * <p>匿名 AI 调用（AI 对话 / Skill）不带 token，后端审计用 guest_id 标记设备身份，
 * 便于计费与风控分析。guest_id 存 localStorage（跨会话持久，同一浏览器同一设备不变），
 * 登录后不删除——匿名→登录的数据归属追踪仍可用。
 */
const GUEST_ID_KEY = 'generator_guest_id'
function getOrCreateGuestId(): string {
  try {
    const existing = localStorage.getItem(GUEST_ID_KEY)
    if (existing) return existing
    const fresh = generateTraceId()
    localStorage.setItem(GUEST_ID_KEY, fresh)
    return fresh
  } catch {
    // localStorage 不可用（隐私模式等）→ 每次请求生成新值，不持久化
    return generateTraceId()
  }
}

/** 当前路由的 fullPath（用于登录后回跳）。若 router 未就绪则返回 null。 */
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
 * <p>幂等保护：第二次调用直接 no-op，避免并发场景下的多次 toast / 多次 push。
 *
 * @param from 当前所在路径（用于登录后 redirect 回跳）
 */
function handleAuthFailure(from: string): void {
  if (isRedirectingToLogin) return
  if (from === '/auth') return // 已在登录页，避免循环

  // 匿名请求（无 token）触发的 1001/401 不跳登录：匿名本就可浏览页面，
  // 跳登录反而打断匿名体验；只有"带 token 的请求失效"才清状态并跳登录。
  const token = localStorage.getItem('token') || localStorage.getItem('client_token')
  if (!token) return

  isRedirectingToLogin = true

  // 1) 清掉 user store（token / refreshToken / userInfo / localStorage 写入）
  try {
    const userStore = useUserStore()
    userStore.clearLocal()
  } catch {
    // store 未安装（如 router 拦截器在 pinia 之前触发）—— 兜底直接清 localStorage
    localStorage.removeItem('token')
    localStorage.removeItem('refresh_token')
  }
  // 2) 清掉 permission store（避免下一轮跳转误用旧权限缓存）
  try {
    const permStore = usePermissionStore()
    permStore.clear()
  } catch {
    /* ignore */
  }
  // 兼容旧 key（部分模块仍在读 client_token / client_permissions）
  localStorage.removeItem('client_token')
  localStorage.removeItem('client_permissions')

  // 2) 跳转登录页（保留来源路径，登录后回跳）
  const redirect =
    from && from !== '/' && !from.startsWith('/auth')
      ? `?redirect=${encodeURIComponent(from)}`
      : ''
  router
    .push(`/auth${redirect}`)
    .catch(() => {
      /* 重复跳同一路由会被 vue-router 拒绝，无害 */
    })

  // 3) 给一帧延迟后再放行标志位，让极端并发场景只触发一次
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
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID().replace(/-/g, '')
  }
  return 'xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx'.replace(/x/g, () =>
    Math.floor(Math.random() * 16).toString(16),
  )
}

/**
 * 从 sessionStorage 读 traceId，读不到则现场生成。
 *
 * <p>隐私模式 / sessionStorage 不可用时 → 现场生成 UUID，不持久化。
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
    return generateTraceId()
  }
}

/**
 * 把响应里的 traceId 写回 sessionStorage（响应优先覆盖入站）。
 */
function syncTraceIdFromResponse(serverTraceId: string | null | undefined): void {
  if (!serverTraceId) return
  try {
    sessionStorage.setItem('generator_trace_id', serverTraceId)
  } catch {
    /* ignore */
  }
}

// ============ 请求拦截器：自动附加 Token + X-Trace-Id ============
request.interceptors.request.use(
  (config: InternalAxiosRequestConfig) => {
    // 兼容新旧 key：新规范存 'token'，parser.ts 等老代码读 'client_token'
    const token =
      localStorage.getItem('token') || localStorage.getItem('client_token')
    if (token && config.headers) {
      config.headers.Authorization = `Bearer ${token}`
    }
    // [P3-now 2026-08-15] 每个请求自动带 X-Trace-Id，让后端日志可串联
    if (config.headers) {
      config.headers['X-Trace-Id'] = getOrCreateTraceId()
    }
    // [匿名开放 2026-08-17] 每个请求带 X-Guest-Id（设备级匿名身份，供后端审计）
    if (config.headers) {
      config.headers['X-Guest-Id'] = getOrCreateGuestId()
    }
    return config
  },
  (error) => Promise.reject(error),
)

// ============ 响应拦截器：统一处理业务错误码 + token 失效跳转 + traceId 回写 ============
request.interceptors.response.use(
  (response: AxiosResponse) => {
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

    // Token 失效 → 静默跳登录（不弹错误 toast，避免与登录提示叠加）
    if (TOKEN_INVALID_CODES.has(code)) {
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
  (error) => {
    // HTTP 层错误（如 401 / 网络异常 / 后端 500）
    const status = error.response?.status
    const backendMsg = error.response?.data?.message as string | undefined
    const backendTraceId = error.response?.data?.traceId as string | undefined

    // [P3-now 2026-08-15] 即便 HTTP 错误也要把响应里的 traceId 回写
    syncTraceIdFromResponse(backendTraceId)

    if (status === HTTP_UNAUTHORIZED) {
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