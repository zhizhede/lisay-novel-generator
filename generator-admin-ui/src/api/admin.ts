import request from './request'

// ==================== 类型定义 ====================

export interface LoginReq {
  username: string
  password: string
}

export interface AdminLoginResp {
  token: string
  refreshToken?: string
  adminName: string
  userType: 'ADMIN'
  roles: string[]
}

/** 用户类型字面量 */
export type UserType = 'ADMIN' | 'CLIENT'

export interface UserInfo {
  id: number
  userType: UserType
  username: string
  nickname: string
  email?: string
  phone?: string
  status: number   // 1=启用 0=禁用
  roles: string[]
  roleIds: number[]
  lastLoginTime?: string
  createdAt: string
}

export interface UserFormReq {
  userType: UserType
  username?: string          // 创建必填，更新忽略
  password?: string          // 创建必填，更新为空=不改
  nickname: string
  email?: string
  phone?: string
  status?: number
  roleIds?: number[]         // 全量替换
}

export interface RoleInfo {
  id: number
  userType: UserType
  code: string
  name: string
  description?: string
  sortOrder?: number
  status: number
  permissionIds: number[]
  permissionDetails?: PermissionInfo[]
  createdAt: string
}

export interface RoleFormReq {
  userType: UserType
  code: string
  name: string
  description?: string
  sortOrder?: number
  status?: number
  permissionIds?: number[]
}

export interface PermissionInfo {
  id: number
  userType: UserType
  code: string
  name: string
  status: number
}

export interface PageResp<T> {
  records: T[]
  total: number
  current: number
  size: number
}

export interface ResetPasswordResp {
  newPassword: string
}

// ==================== Auth ====================

/** 管理员登录 */
export const adminLogin = (data: LoginReq) =>
  request.post<AdminLoginResp>('/admin/login', data)

/** 用 refresh token 换发新 token（request.ts 拦截器自动续期使用） */
export const adminRefresh = (data: { refreshToken: string }) =>
  request.post<AdminLoginResp>('/admin/refresh', data)

/** 健康检查 */
export const adminHealth = () => request.get<string>('/admin/health')

// ==================== 用户管理 ====================

/** 用户列表（userType 必填：ADMIN / CLIENT） */
export const listUsers = (params: {
  userType: UserType
  keyword?: string
  status?: number
  current?: number
  size?: number
}) => request.get<PageResp<UserInfo>>('/admin/users', { params })

/** 用户详情 */
export const getUser = (userType: UserType, id: number) =>
  request.get<UserInfo>(`/admin/users/${userType}/${id}`)

/** 创建用户（userType 必填，password 必填） */
export const createUser = (data: UserFormReq) =>
  request.post<number>('/admin/users', data)

/** 更新用户 */
export const updateUser = (userType: UserType, id: number, data: UserFormReq) =>
  request.put<void>(`/admin/users/${userType}/${id}`, data)

/** 启停用户 */
export const updateUserStatus = (userType: UserType, id: number, status: number) =>
  request.put<void>(`/admin/users/${userType}/${id}/status`, null, { params: { status } })

/** 重置密码 */
export const resetPassword = (userType: UserType, id: number) =>
  request.post<ResetPasswordResp>(`/admin/users/${userType}/${id}/reset-password`)

/** 删除用户 */
export const deleteUser = (userType: UserType, id: number) =>
  request.delete<void>(`/admin/users/${userType}/${id}`)

/** 分配角色（覆盖式） */
export const assignRoles = (userType: UserType, id: number, roleIds: number[]) =>
  request.put<void>(`/admin/users/${userType}/${id}/roles`, roleIds)

// ==================== 角色管理 ====================

/** 角色列表 */
export const listRoles = (params: {
  userType: UserType
  keyword?: string
  current?: number
  size?: number
}) => request.get<PageResp<RoleInfo>>('/admin/roles', { params })

/** 角色详情（带权限详情） */
export const getRole = (userType: UserType, id: number) =>
  request.get<RoleInfo>(`/admin/roles/${userType}/${id}`)

/** 创建角色 */
export const createRole = (data: RoleFormReq) =>
  request.post<number>('/admin/roles', data)

/** 更新角色 */
export const updateRole = (userType: UserType, id: number, data: RoleFormReq) =>
  request.put<void>(`/admin/roles/${userType}/${id}`, data)

/** 删除角色 */
export const deleteRole = (userType: UserType, id: number) =>
  request.delete<void>(`/admin/roles/${userType}/${id}`)

/** 分配权限（覆盖式） */
export const assignPermissions = (userType: UserType, id: number, permissionIds: number[]) =>
  request.put<void>(`/admin/roles/${userType}/${id}/permissions`, permissionIds)

/** 列出所有可用权限（用于分配时多选） */
export const listPermissions = (userType: UserType) =>
  request.get<PermissionInfo[]>('/admin/roles/permissions', { params: { userType } })
