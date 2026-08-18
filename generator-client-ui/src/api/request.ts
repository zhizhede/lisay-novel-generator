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
// [2026-08-19 根因修复] 绝不能在实例级写死 'Content-Type': 'application/json'。
// 原因：axios 默认 transformRequest 在数据是普通对象时自动设置 application/json；
// 但若此处写死，上传 FormData 时 hasJSONContentType=true 会触发
// JSON.stringify(formDataToJSON(data)) —— 把 {file: File} 转成 {"file":{"uid":...}}，
// 后端 @RequestParam MultipartFile 从 application/json body 里拿不到文件，
// 参数绑定异常兜底 3000，前端拿到 data:null 误报"任务已启动"（本 bug 根因）。
// 删除默认值后：JSON 请求由 axios 自动加 application/json；FormData 请求保持
// FormData 原样，交给浏览器自动生成 multipart/form-data; boundary=...。
const request: AxiosInstance = axios.create({
  baseURL: '/api',
  timeout: 30000,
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

/** Refresh token 的 localStorage key（与 stores/user.ts REFRESH_TOKEN_KEY 一致）。 */
const REFRESH_TOKEN_KEY = 'refresh_token'

/** Refresh 接口路径（相对 baseURL，与后端 /api/auth/refresh 对齐）。 */
const REFRESH_PATH = '/auth/refresh'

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
  baseURL: '/api',
  timeout: 30000,
})

/**
 * 续期并发去重：多个并发请求同时 token 失效时，只发一次 refresh 请求，
 * 其余请求 await 同一个 promise，避免雪崩。
 */
let refreshPromise: Promise<boolean> | null = null

/**
 * 用 refreshToken 换发新的 access token（静默续期）。
 *
 * <p>成功时同步更新 localStorage（token / client_token / refresh_token）与
 * Pinia user store，返回 true；失败（无 refreshToken / 接口报错 / 业务失败）返回 false。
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
        const newToken = body.data.token
        const newRefreshToken = body.data.refreshToken || refreshToken
        localStorage.setItem('token', newToken)
        localStorage.setItem('client_token', newToken) // 兼容 parser.ts 等老 key 读取方
        localStorage.setItem(REFRESH_TOKEN_KEY, newRefreshToken)
        // 同步 Pinia user store（仅当 store 已安装；失败不影响 localStorage 主路径）
        try {
          const userStore = useUserStore()
          userStore.token.value = newToken
          userStore.refreshToken.value = newRefreshToken
        } catch {
          /* store 未安装 → 忽略，localStorage 已是最新 */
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

    // Token 失效 → 先尝试静默续期（refresh_token 换新 token），成功则重放原请求；
    // 续期失败才跳登录（不弹错误 toast，避免与登录提示叠加）。
    // 匿名请求（无 token）不续期：直接走 handleAuthFailure（内部对匿名请求跳过跳转）。
    if (TOKEN_INVALID_CODES.has(code)) {
      const config = response.config as InternalAxiosRequestConfig & {
        _authRetried?: boolean
      }
      const hasToken = Boolean(
        localStorage.getItem('token') || localStorage.getItem('client_token'),
      )
      if (hasToken && !isRefreshRequest(config?.url) && !hasAuthRetried(config)) {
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
    // [2026-08-19] reject 的 Error 携带 code / response 信息，供调用方精确判断
    // （如 ParseUpload 需要识别 6208 同名任务并跳转到已有任务）。之前只抛裸 Error，
    // 上层只能从 message 里碰运气，ExtractDuplicateJobId 完全失效。
    const traceIdSuffix = traceId ? ` (traceId: ${traceId})` : ''
    ElMessage.error(`${message || '请求失败'}${traceIdSuffix}`)
    const bizError = new Error(message || 'Error') as Error & {
      code?: number
      response?: { data?: unknown }
    }
    bizError.code = code
    bizError.response = { data: body }
    return Promise.reject(bizError)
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
      const hasToken = Boolean(
        localStorage.getItem('token') || localStorage.getItem('client_token'),
      )
      if (hasToken && !isRefreshRequest(config?.url) && !hasAuthRetried(config)) {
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