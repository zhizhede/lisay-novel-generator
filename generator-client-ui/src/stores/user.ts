import { defineStore } from 'pinia'
import { ref } from 'vue'
import { clientLogin, clientLogout, clientMe, clientRegister } from '../api/auth'
import type { LoginResp, UserInfoResp } from '../api/auth'

/** localStorage token key（与 request.ts 拦截器保持一致） */
export const TOKEN_KEY = 'token'
/** localStorage refresh token key（备用，目前仅存储暂未使用） */
export const REFRESH_TOKEN_KEY = 'refresh_token'

/**
 * 当前登录用户状态。
 *
 * <p>持久化策略：
 * <ul>
 *   <li>{@code token} / {@code refreshToken}：存 localStorage，由 {@code request.ts} 拦截器读取</li>
 *   <li>{@code userInfo}：存 Pinia store（进程级）</li>
 * </ul>
 */
export const useUserStore = defineStore('user', () => {
  const token = ref<string | null>(localStorage.getItem(TOKEN_KEY))
  const refreshToken = ref<string | null>(localStorage.getItem(REFRESH_TOKEN_KEY))
  const userInfo = ref<UserInfoResp | null>(null)

  /** 是否已登录（仅 token 存在即视为已登录，userInfo 在路由守卫处按需拉取） */
  const isLoggedIn = () => Boolean(token.value)

  /**
   * 登录。
   * @throws Error 后端业务异常（密码错误、账号禁用等）
   */
  async function login(username: string, password: string) {
    // axios post 泛型推断返回 AxiosResponse<T>，但 response 拦截器已在运行时 unwrap data
    const resp = (await clientLogin({ username, password })) as unknown as LoginResp
    token.value = resp.token
    refreshToken.value = resp.refreshToken
    localStorage.setItem(TOKEN_KEY, resp.token)
    localStorage.setItem(REFRESH_TOKEN_KEY, resp.refreshToken)
    // 用登录响应直接构造 userInfo，避免再多一次 /me 请求
    userInfo.value = {
      id: resp.userId,
      username: resp.username,
      nickname: resp.nickname,
      // email/avatar 留空，按需在 /my-ai-config 等页面再拉 /me
      email: undefined,
      avatar: undefined,
      roles: resp.roles,
    }
  }

  /**
   * 注册。注册成功后由调用方自行触发登录。
   */
  async function register(username: string, password: string, confirmPassword: string) {
    await clientRegister({ username, password, confirmPassword })
  }

  /**
   * 拉取当前用户信息（用于刷新头像、角色、邮箱等动态字段）。
   */
  async function fetchMe() {
    if (!token.value) return null
    const me = (await clientMe()) as unknown as UserInfoResp
    userInfo.value = me
    return me
  }

  /**
   * 登出。
   *
   * <p>后端 {@code /api/client/logout} 无状态设计：仅让 refresh token 失效。
   * 即使后端调用失败也继续清理前端状态（避免用户卡在"半登出"状态）。
   */
  async function logout() {
    try {
      await clientLogout()
    } catch (e) {
      // ignore: 后端失败不阻断前端清理
      console.warn('[user] logout 调用失败，继续清理前端状态', e)
    } finally {
      clearLocal()
    }
  }

  /** 清理所有本地状态（无后端调用）。 */
  function clearLocal() {
    token.value = null
    refreshToken.value = null
    userInfo.value = null
    localStorage.removeItem(TOKEN_KEY)
    localStorage.removeItem(REFRESH_TOKEN_KEY)
  }

  return {
    token,
    refreshToken,
    userInfo,
    isLoggedIn,
    login,
    register,
    fetchMe,
    logout,
    clearLocal,
  }
})