/**
 * 认证相关 API（admin 端）。
 *
 * <p>{@code fetchMyPermissions()} 启动时调一次缓存到 localStorage，
 * 用于 router beforeEach 权限校验 + Layout 菜单按权限过滤。
 */
import request from './request'

/** 当前用户基础信息。 */
export interface AdminMeVO {
  userId: number
  username: string
  userType: string
  roles: string[]
}

/** localStorage 缓存 key。 */
const KEY_PERMS = 'admin_permissions'
const KEY_ME = 'admin_me'

/** 取缓存的权限码列表（不调后端）。 */
export function getCachedPermissions(): string[] {
  try {
    const raw = localStorage.getItem(KEY_PERMS)
    if (!raw) return []
    return JSON.parse(raw) as string[]
  } catch {
    return []
  }
}

/** 取缓存的我信息。 */
export function getCachedMe(): AdminMeVO | null {
  try {
    const raw = localStorage.getItem(KEY_ME)
    if (!raw) return null
    return JSON.parse(raw) as AdminMeVO
  } catch {
    return null
  }
}

/** 清空缓存（退出登录时）。 */
export function clearAuthCache() {
  localStorage.removeItem(KEY_PERMS)
  localStorage.removeItem(KEY_ME)
}

/** 是否登录（兼容旧版只读 token 的场景）。 */
export function isLoggedIn(): boolean {
  return !!localStorage.getItem('token')
}

/** 拉取当前用户基础信息（GET /api/admin/me）。 */
export async function fetchMe(): Promise<AdminMeVO> {
  const res: any = await request.get('/admin/me')
  const me: AdminMeVO = res?.data ?? res
  localStorage.setItem(KEY_ME, JSON.stringify(me))
  return me
}

/** 拉取当前用户所有权限码（GET /api/admin/me/permissions）。 */
export async function fetchMyPermissions(): Promise<string[]> {
  const res: any = await request.get('/admin/me/permissions')
  // 后端返回 Result<List<String>>，unwrap data
  const perms: string[] = Array.isArray(res) ? res : (res?.data ?? [])
  localStorage.setItem(KEY_PERMS, JSON.stringify(perms))
  return perms
}

/** 启动时一次拉完（me + permissions），用于 router 守卫 + 菜单渲染。 */
export async function loadAuthContext(): Promise<{ me: AdminMeVO; perms: string[] }> {
  const [me, perms] = await Promise.all([fetchMe(), fetchMyPermissions()])
  return { me, perms }
}

/** 判断某权限码是否在用户权限列表里（支持通配符：novel:material:*）。 */
export function hasPermission(perms: string[], code: string | null | undefined): boolean {
  if (!code) return true // 无要求视为放行
  if (perms.includes(code)) return true
  // 通配符匹配
  const idx = code.lastIndexOf(':')
  if (idx > 0) {
    const prefix = code.substring(0, idx) + ':*'
    if (perms.includes(prefix)) return true
  }
  return false
}