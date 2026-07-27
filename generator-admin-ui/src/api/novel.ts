/**
 * 小说项目管理 API（前端 ↔ 后端 §3 ① 项目空间）。
 *
 * <p>路径映射：
 * <ul>
 *   <li>前端 axios baseURL = {@code /admin-api}</li>
 *   <li>Vite proxy: {@code /admin-api/*} → {@code http://localhost:8080/api/*}</li>
 *   <li>因此前端写 {@code /admin/novel/projects} → 实际打到 {@code /api/admin/novel/projects}</li>
 * </ul>
 *
 * <p>详见后端 {@code AdminNovelProjectController}。
 */
import request from './request'

/** 列表项（精简字段，无 description）。 */
export interface NovelProjectListItem {
  id: number
  code: string
  title: string
  genre: string
  styleGuideId: number | null
  targetChapterCount: number | null
  targetWordCount: number | null
  status: number
  createTime: string
  updateTime: string
}

/** 详情（含 description）。 */
export interface NovelProjectDetailVO extends NovelProjectListItem {
  description: string
  createdBy: number | null
  updatedBy: number | null
}

/** 列表返回（与后端 PageResp 一致）。 */
export interface NovelProjectPageResp {
  records: NovelProjectListItem[]
  total: number
  current: number
  size: number
}

/** 创建表单（与后端 NovelProjectCreateFormReq 一致）。 */
export interface NovelProjectCreateForm {
  code: string
  title: string
  genre?: string
  styleGuideId?: number
  targetChapterCount?: number
  targetWordCount?: number
  description?: string
}

/** 更新表单（与后端 NovelProjectUpdateFormReq 一致，含乐观锁 version）。 */
export interface NovelProjectUpdateForm {
  title?: string
  genre?: string
  styleGuideId?: number
  targetChapterCount?: number
  targetWordCount?: number
  description?: string
  status?: number
  /** 乐观锁版本（强必传，由详情获取）。 */
  version?: number
}

/** 列表查询条件（与后端 NovelProjectQueryDTO 一致）。 */
export interface NovelProjectQuery {
  keyword?: string
  status?: number
  current?: number
  size?: number
}

/** 业务状态枚举（与 NovelConstants.STATUS_* 对齐）。 */
export const NOVEL_STATUS_OPTIONS: Array<{ label: string; value: number; type: string }> = [
  { label: '草稿', value: 0, type: 'info' },
  { label: '生成中', value: 1, type: 'warning' },
  { label: '已生成', value: 2, type: 'success' },
  { label: '已校对', value: 3, type: 'success' },
  { label: '已发布', value: 4, type: 'success' },
  { label: '生成失败', value: 5, type: 'danger' },
]

export function getStatusLabel(status: number): string {
  return NOVEL_STATUS_OPTIONS.find((s) => s.value === status)?.label ?? '未知'
}

export function getStatusType(status: number): string {
  return NOVEL_STATUS_OPTIONS.find((s) => s.value === status)?.type ?? 'info'
}

/** 标准 Result 响应（与后端 Result<T> 一致）。 */
export interface ApiResult<T> {
  code: number
  message: string
  data: T
  timestamp: number
}

// ==================== 5 个 CRUD 端点 ====================

export function listProjects(query: NovelProjectQuery): Promise<ApiResult<NovelProjectPageResp>> {
  return request.get('/admin/novel/projects', { params: query })
}

export function getProject(id: number): Promise<ApiResult<NovelProjectDetailVO>> {
  return request.get(`/admin/novel/projects/${id}`)
}

export function createProject(form: NovelProjectCreateForm): Promise<ApiResult<number>> {
  return request.post('/admin/novel/projects', form)
}

export function updateProject(id: number, form: NovelProjectUpdateForm): Promise<ApiResult<void>> {
  return request.put(`/admin/novel/projects/${id}`, form)
}

export function deleteProject(id: number): Promise<ApiResult<void>> {
  return request.delete(`/admin/novel/projects/${id}`)
}
