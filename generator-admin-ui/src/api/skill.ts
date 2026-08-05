/**
 * AI Skill 库 API（前端 ↔ 后端 SkillAdminController）。
 *
 * <p>Skill 是 LLM Prompt 的"前置系统提示词 / 指令模板"，在调用 LLM 之前自动注入。
 * 当前已 DB 化（ai_skill_definition 表 + SkillRegistryInitializer 热 reload）。
 *
 * <p>前端路径：
 * <ul>
 *   <li>{@code /admin/ai/skill/codes}    → {@code GET /api/admin/ai/skill/codes}（codes 列表）</li>
 *   <li>{@code /admin/ai/skill/{code}}   → {@code GET /api/admin/ai/skill/{code}}（详情）</li>
 *   <li>{@code /admin/ai/skill/{code}}   → {@code PUT /api/admin/ai/skill/{code}}（更新）</li>
 *   <li>{@code /admin/ai/skill/reload}   → {@code POST /api/admin/ai/skill/reload}（reload）</li>
 *   <li>{@code /admin/ai/skill/{code}/audit} → {@code GET /api/admin/ai/skill/{code}/audit}（审计）</li>
 * </ul>
 */
import request from './request'

/** Skill 代码项（轻量，仅 code / name / version / enabled / scope）。 */
export interface AiSkillCodeVO {
  code: string
  name: string
  version: number
  enabled: boolean
  scope?: string
  description?: string
}

/** Skill 详情（含 content / skillType / tags / metadata）。 */
export interface AiSkillDetailVO extends AiSkillCodeVO {
  content: string
  skillType?: string
  tags?: string[]
  metadata?: Record<string, unknown>
  cacheVersion?: number
  createTime?: string
  updateTime?: string
  createdBy?: string
  updatedBy?: string
}

/** Skill 更新表单。 */
export interface AiSkillUpdateForm {
  name?: string
  content?: string
  skillType?: string
  enabled?: boolean
  tags?: string[]
  description?: string
  metadata?: Record<string, unknown>
  /** 乐观锁版本（强必传）。 */
  cacheVersion: number
}

/** 通用返回（与后端 Result 一致）。 */
export interface ApiResult<T> {
  code: number
  message: string
  data: T
  traceId?: string
}

/** 列出所有 Skill code（用于"生成弹窗"下拉选择）。 */
export function listSkillCodes(): Promise<AiSkillCodeVO[]> {
  // 后端直接返回数组（不在 Result.data 里），前端 unwrap 一层
  return request.get('/admin/ai/skill/codes', { unwrap: true }) as unknown as Promise<AiSkillCodeVO[]>
}

/** 列出所有 Skill code（带 Result.data 包装的版本，部分接口用这种）。 */
export function listSkillCodesWrapped(): Promise<ApiResult<AiSkillCodeVO[]>> {
  return request.get('/admin/ai/skill/codes') as unknown as Promise<ApiResult<AiSkillCodeVO[]>>
}

/** 获取 Skill 详情。 */
export function getSkill(code: string): Promise<ApiResult<AiSkillDetailVO>> {
  return request.get(`/admin/ai/skill/${encodeURIComponent(code)}`) as unknown as Promise<ApiResult<AiSkillDetailVO>>
}

/** 更新 Skill。 */
export function updateSkill(code: string, form: AiSkillUpdateForm): Promise<ApiResult<void>> {
  return request.put(`/admin/ai/skill/${encodeURIComponent(code)}`, form) as unknown as Promise<ApiResult<void>>
}

/** 热 reload SkillRegistry（重新加载 DB → 内存）。 */
export function reloadSkills(): Promise<ApiResult<{ reloaded: number }>> {
  return request.post('/admin/ai/skill/reload') as unknown as Promise<ApiResult<{ reloaded: number }>>
}

/** 审计记录。 */
export interface AiSkillAuditVO {
  id: number
  skillCode: string
  action: string
  beforeContent?: string
  afterContent?: string
  operator: string
  operatedAt: string
  remark?: string
}

export function getSkillAudit(code: string): Promise<ApiResult<AiSkillAuditVO[]>> {
  return request.get(`/admin/ai/skill/${encodeURIComponent(code)}/audit`) as unknown as Promise<ApiResult<AiSkillAuditVO[]>>
}