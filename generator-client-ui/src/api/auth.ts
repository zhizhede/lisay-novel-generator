/**
 * Client 端认证 API。
 *
 * <p>原 5 个函数（clientLogin / clientRegister / clientRefresh / clientMe / clientLogout）
 * 保持向后兼容（P3 已用）。
 *
 * <p>P4 D-14 新增 6 个函数（fetchMe / fetchMyPermissions / loadAuthContext / hasPermission /
 * getCachedPermissions / getCachedMe / clearAuthCache）用于 router 守卫 + 菜单权限过滤。
 */
import request from './request'


/** 登录请求体（与后端 {@code auth.admin.api.form.LoginReq} 对齐） */
export interface LoginBody {
  username: string
  password: string
}

/** 注册请求体（与后端 {@code auth.client.api.form.RegisterReq} 对齐） */
export interface RegisterBody {
  username: string
  password: string
  confirmPassword: string
}

/** 登录响应（与后端 {@code auth.client.api.vo.LoginResp} 对齐） */
export interface LoginResp {
  token: string
  refreshToken: string
  userId: number
  username: string
  nickname: string
  userType: string
  roles: string[]
}

/** 当前用户信息（与后端 {@code auth.client.api.vo.UserInfoResp} 对齐） */
export interface UserInfoResp {
  id: number
  username: string
  nickname: string
  email?: string
  avatar?: string
  roles: string[]
}

/** Refresh token 请求体（与后端 {@code auth.client.api.form.RefreshReq} 对齐） */
export interface RefreshBody {
  refreshToken: string
}

// ──────────── 原 P3 函数（保留） ────────────

export function clientLogin(data: LoginBody) {
  return request.post<LoginResp>('/auth/login', data)
}

export function clientRegister(data: RegisterBody) {
  return request.post('/auth/register', data)
}

export function clientRefresh(data: RefreshBody) {
  return request.post<LoginResp>('/auth/refresh', data)
}

export function clientMe() {
  return request.get<UserInfoResp>('/me')
}

export function clientLogout() {
  return request.post('/logout')
}

// ──────────── P4 D-14 新增：权限码拉取 + 缓存 + 守卫 helper ────────────

const KEY_PERMS = 'client_permissions'
const KEY_ME = 'client_me'

export interface ClientMeVO {
  userId: number
  username: string
  userType: string
  roles: string[]
}

export function getCachedPermissions(): string[] {
  try {
    const raw = localStorage.getItem(KEY_PERMS)
    if (!raw) return []
    return JSON.parse(raw) as string[]
  } catch { return [] }
}

export function getCachedMe(): ClientMeVO | null {
  try {
    const raw = localStorage.getItem(KEY_ME)
    if (!raw) return null
    return JSON.parse(raw) as ClientMeVO
  } catch { return null }
}

export function clearAuthCache() {
  localStorage.removeItem(KEY_PERMS)
  localStorage.removeItem(KEY_ME)
}

export async function fetchMyPermissions(): Promise<string[]> {
  const res: any = await request.get('/client/me/permissions')
  const perms: string[] = Array.isArray(res) ? res : (res?.data ?? [])
  localStorage.setItem(KEY_PERMS, JSON.stringify(perms))
  return perms
}

/**
 * 启动时一次性拉取权限 + me（me 通过 userStore.fetchMe 拿）。
 * @deprecated 直接调 fetchMyPermissions + userStore.fetchMe
 */
export async function loadAuthContext(): Promise<{ me: ClientMeVO | null; perms: string[] }> {
  const perms = await fetchMyPermissions()
  return { me: getCachedMe(), perms }
}

export function hasPermission(perms: string[], code: string | null | undefined): boolean {
  if (!code) return true
  if (perms.includes(code)) return true
  const idx = code.lastIndexOf(':')
  if (idx > 0) {
    const prefix = code.substring(0, idx) + ':*'
    if (perms.includes(prefix)) return true
  }
  return false
}

// ──────────── P4 待实现：AI 流式生成续传 token ────────────
//
// 用于 TemplateGenerateDialog.vue 的"中断续传"功能。后端 resume token 端点暂未实现
// （P4 阶段工作），这里提供前端 stub 让模块可以正常加载：
// - 调用立即返回空字符串
// - 控制台输出一次 warn 提示开发者该能力暂不可用
//
// 后端真正实现后，把这个 stub 替换为真实调用即可。
let computeResumeTokenWarned = false
export async function computeResumeToken(
  _targetId: number,
  _skillCode: string,
  _accumulated: string,
): Promise<string> {
  if (!computeResumeTokenWarned) {
    computeResumeTokenWarned = true
    console.warn(
      '[auth] computeResumeToken 是 P4 stub：后端 AI 流式生成的 resume token 端点尚未实现，'
        + '当前调用返回空字符串，"中断续传"功能暂时不可用。',
    )
  }
  return ''
}