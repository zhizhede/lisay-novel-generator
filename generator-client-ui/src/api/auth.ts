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

/**
 * 客户端登录。返回 {token, refreshToken, userId, username, nickname, userType, roles}。
 *
 * <p>注：response 拦截器已统一 unwrap data，这里泛型仅作 IDE 提示用，TS 类型不会强制 narrow。
 * 详见 {@link ./request.ts}。
 */
export function clientLogin(data: LoginBody) {
  return request.post<LoginResp>('/auth/login', data)
}

/**
 * 客户端注册。成功后由调用方再走一次 {@link clientLogin} 拿 token。
 */
export function clientRegister(data: RegisterBody) {
  return request.post('/auth/register', data)
}

/**
 * 用 refresh token 换取新的 access token + refresh token。
 */
export function clientRefresh(data: RefreshBody) {
  return request.post<LoginResp>('/auth/refresh', data)
}

/**
 * 拉取当前登录用户信息（需要 Authorization）。
 */
export function clientMe() {
  return request.get<UserInfoResp>('/client/me')
}

/**
 * 登出（让 refresh token 失效）。失败也不抛错，由调用方决定如何处理。
 */
export function clientLogout() {
  return request.post('/client/logout')
}