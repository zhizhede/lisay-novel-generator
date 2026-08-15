/**
 * Client 端"我的"5 库 API（projects / characters / outlines / chapter-outlines / chapters / materials）。
 *
 * <p>后端 {@code /api/client/novel/*} 自动按 created_by 过滤，只返回当前用户的数据。
 *
 * <p>P0/P1 修复（2026-08-13）：
 * <ul>
 *   <li>所有 {@code create* / update*} 函数已从 {@code any} 改为强类型 Form interface</li>
 *   <li>Form 字段与后端 {@code *FormReq.java} 一一对应，杜绝"幻觉字段"</li>
 *   <li>删除一切后端不存在的字段（structureJson / status / outlineId / category）</li>
 * </ul>
 */
import request from './request'

// ═══════════════════════════════════════════════════════════════════════
//  强类型 Form（与后端 *FormReq.java 字段一一对齐）
// ═══════════════════════════════════════════════════════════════════════

/** 项目创建表单 — 对齐 NovelProjectCreateFormReq */
export interface ProjectCreateForm {
  /** 项目代码（项目内唯一） */
  code: string
  /** 项目标题 */
  title: string
  /** 题材：玄幻/都市/科幻/历史/古风/西幻/悬疑 */
  genre: string
  /** 可选：风格指南 ID */
  styleGuideId?: number
  /** 可选：目标章节数 */
  targetChapterCount?: number
  /** 可选：目标总字数 */
  targetWordCount?: number
  /** 可选：项目描述 */
  description?: string
}

export interface ProjectUpdateForm {
  title?: string
  genre?: string
  styleGuideId?: number
  targetChapterCount?: number
  targetWordCount?: number
  description?: string
}

/** 角色档案 — 对齐 CharacterCreateFormReq（占位，避免 TS 报错） */
export interface CharacterCreateForm {
  projectId: number
  name: string
  role?: string
  summary?: string
  profileJson?: string
}

/** 大纲创建表单 — 对齐 NovelOutlineCreateFormReq */
export interface OutlineCreateForm {
  projectId: number
  /** @NotBlank @Size(256) */
  title: string
  /** 可选 @Size(4096) */
  summary?: string
  /** 可选：tree / flat（@Pattern） */
  structureType?: 'tree' | 'flat'
  /** 可选：总章节数 1-9999 */
  totalChapters?: number
  /** 可选：总卷数 0-999 */
  totalVolumes?: number
}

export interface OutlineUpdateForm {
  title?: string
  summary?: string
  structureType?: 'tree' | 'flat'
  totalChapters?: number
  totalVolumes?: number
}

/** 细纲创建表单 — 对齐 NovelChapterOutlineCreateFormReq */
export interface ChapterOutlineCreateForm {
  /** @NotNull @Min(1) */
  projectId: number
  /** @NotNull @Min(1) — 所属大纲 */
  outlineId: number
  /** 可选：所属卷 */
  volumeId?: number
  /** @NotNull @Min(1) @Max(99999) — 章号（项目内全局唯一） */
  chapterNo: number
  /** @NotBlank @Size(256) */
  title: string
  summary?: string
  conflict?: string
  emotionArc?: string
  /** JSON 字符串 */
  keyScenes?: string
  /** JSON 字符串 */
  charactersMentioned?: string
  povCharacterId?: number
  wordCountTarget?: number
  /** 默认 'v1' */
  versionTag?: string
}

export interface ChapterOutlineUpdateForm {
  volumeId?: number
  chapterNo?: number
  title?: string
  summary?: string
  conflict?: string
  emotionArc?: string
  keyScenes?: string
  charactersMentioned?: string
  povCharacterId?: number
  wordCountTarget?: number
  versionTag?: string
  /** 仅允许 0(草稿) / 3(已校对) 直写 */
  status?: '0' | '3'
}

/** 章节创建表单 — 对齐 NovelChapterCreateFormReq */
export interface ChapterCreateForm {
  /** @NotNull @Min(1) */
  projectId: number
  /** 可选：所属卷 */
  volumeId?: number
  /** 可选：对应细纲 ID */
  chapterOutlineId?: number
  /** @NotNull @Min(1) @Max(99999) — 章号 */
  chapterNo: number
  /** @NotBlank @Size(256) */
  title: string
  /** 可选 @Size(1_000_000) — 草稿正文 */
  content?: string
  /** 可选 @Size(32) — 版本标签 */
  currentVersionTag?: string
}

export interface ChapterUpdateForm {
  volumeId?: number
  chapterOutlineId?: number
  chapterNo?: number
  title?: string
  content?: string
  wordCount?: number
  /** 仅允许 0(草稿) / 3(已校对) 直写 */
  status?: '0' | '3'
}

/** 素材创建表单 — 对齐 MaterialCreateFormReq */
export interface MaterialCreateForm {
  /** @NotBlank */
  code: string
  /** @NotBlank */
  title: string
  /** @NotBlank — 类型（CHARACTER/SCENE/PLOT/...） */
  type: string
  /** 可选 — 分类 ID（注意：前端之前误传为 category，实为 categoryId） */
  categoryId?: number
  summary?: string
  content?: string
  payload?: string
  keywords?: string
  sourceType?: string
  sourceRef?: string
  /** 可选 — 所属项目 ID（若填必须 ≥1） */
  projectId?: number
  /** 可见性：0=PRIVATE 1=PROJECT 2=PUBLIC */
  visibility?: 0 | 1 | 2
  tagIds?: number[]
}

export interface MaterialUpdateForm {
  title?: string
  type?: string
  categoryId?: number
  summary?: string
  content?: string
  payload?: string
  keywords?: string
  sourceType?: string
  sourceRef?: string
  visibility?: 0 | 1 | 2
  tagIds?: number[]
}

// ═══════════════════════════════════════════════════════════════════════
//  通用响应类型
// ═══════════════════════════════════════════════════════════════════════

/** 通用 PageResp 解包 */
export interface PageResp<T> {
  records: T[]
  total: number
  current: number
  size: number
}

/** 后端 R<T> 解包结果 */
export interface ApiResult<T> {
  code: number
  message?: string
  data?: T
}

/** SSE 流式事件 */
export interface StreamEvent {
  type: 'delta' | 'done' | 'error'
  text?: string
  accumulated?: string
  entityId?: number
  meta?: Record<string, unknown>
  message?: string
}

/** Generation 入参（流式生成） */
export interface GenerationForm {
  /**
   * 生成类型：outline | chapter-outline | chapter | material。
   * P0 端到端验证 (2026-08-14) 修复: 必须传 kind,否则后端 BizException 4332。
   * 流式生成不再靠 URL 推断 kind,而是要求调用方显式声明,与 GenerationStreamReq 对齐。
   */
  kind?: 'outline' | 'chapter-outline' | 'chapter' | 'material'
  skillCode: string
  targetId: number
  userInput: string
  skeletonCode?: string
  extra?: Record<string, unknown>
}

// ═══════════════════════════════════════════════════════════════════════
//  6 个 list 端点
// ═══════════════════════════════════════════════════════════════════════

export function listMyProjects(current = 1, size = 20) {
  return request.get('/client/novel/my-projects', { params: { current, size } })
}
export function listMyCharacters(current = 1, size = 20) {
  return request.get('/client/novel/my-characters', { params: { current, size } })
}
export function listMyOutlines(current = 1, size = 20) {
  return request.get('/client/novel/my-outlines', { params: { current, size } })
}
export function listMyChapterOutlines(current = 1, size = 20) {
  return request.get('/client/novel/my-chapter-outlines', { params: { current, size } })
}
export function listMyChapters(current = 1, size = 20) {
  return request.get('/client/novel/my-chapters', { params: { current, size } })
}
export function listMyMaterials(current = 1, size = 20) {
  return request.get('/client/novel/my-materials', { params: { current, size } })
}

// ═══════════════════════════════════════════════════════════════════════
//  4 个 generate-stream 端点（SSE）
// ═══════════════════════════════════════════════════════════════════════

function streamPost(
  url: string,
  form: GenerationForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
): () => void {
  const ctrl = new AbortController()
  // streamPost 用原生 fetch（不走 axios），不会自动拼接 baseURL='/api'。
  // 这里手动拼上 '/api' 前缀，与 request.get/post 等 axios 调用风格保持一致，
  // 让 vite proxy 把 /api/* 转发到后端 Spring Boot。
  // P0 端到端验证 (2026-08-14) 修复: 必须手动注入 Authorization,
  // 否则 AuthInterceptor 会拒绝 SSE 链路 (1001 未登录)。
  // axios 拦截器在 request.ts 已自动注入,但 streamPost 走原生 fetch,需要手动做一次。
  const token =
    localStorage.getItem('token') || localStorage.getItem('client_token') || ''
  const headers: Record<string, string> = { 'Content-Type': 'application/json' }
  if (token) headers.Authorization = `Bearer ${token}`
  fetch(`/api${url}`, {
    method: 'POST',
    headers,
    body: JSON.stringify(form),
    signal: ctrl.signal,
    credentials: 'include',
  })
    .then(async (resp) => {
      if (!resp.ok || !resp.body) throw new Error(`HTTP ${resp.status}`)
      const reader = resp.body.getReader()
      const decoder = new TextDecoder('utf-8')
      let buffer = ''
      // eslint-disable-next-line no-constant-condition
      while (true) {
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        let idx
        // eslint-disable-next-line no-cond-assign
        while ((idx = buffer.indexOf('\n\n')) !== -1) {
          const raw = buffer.slice(0, idx)
          buffer = buffer.slice(idx + 2)
          let eventName = 'message'
          const dataLines: string[] = []
          for (const line of raw.split('\n')) {
            if (line.startsWith('event:')) eventName = line.slice(6).trim()
            else if (line.startsWith('data:')) dataLines.push(line.slice(5).trim())
          }
          const data = dataLines.join('')
          if (!data) continue
          try {
            const payload = JSON.parse(data)
            onEvent({ type: eventName as StreamEvent['type'], ...payload } as StreamEvent)
          } catch { /* ignore */ }
        }
      }
    })
    .catch((err) => {
      if (err.name !== 'AbortError') onError(err as Error)
    })
  return () => ctrl.abort()
}

export function generateMyChapterStreamed(
  form: GenerationForm, onEvent: (e: StreamEvent) => void, onError: (e: Error) => void,
) { return streamPost('/client/novel/my-chapters/generate-stream', form, onEvent, onError) }
export function generateMyChapterOutlineStreamed(
  form: GenerationForm, onEvent: (e: StreamEvent) => void, onError: (e: Error) => void,
) { return streamPost('/client/novel/my-chapter-outlines/generate-stream', form, onEvent, onError) }
export function generateMyOutlineStreamed(
  form: GenerationForm, onEvent: (e: StreamEvent) => void, onError: (e: Error) => void,
) { return streamPost('/client/novel/my-outlines/generate-stream', form, onEvent, onError) }
export function generateMyMaterialStreamed(
  form: GenerationForm, onEvent: (e: StreamEvent) => void, onError: (e: Error) => void,
) { return streamPost('/client/novel/my-materials/generate-stream', form, onEvent, onError) }

// ═══════════════════════════════════════════════════════════════════════
//  Template 选择器 stub（P4 待实现）
// ═══════════════════════════════════════════════════════════════════════

export interface TemplateItem {
  id?: string
  code?: string
  name?: string
  description?: string
}
export async function listTemplates(_keyword?: string): Promise<TemplateItem[]> {
  return []
}

// ═══════════════════════════════════════════════════════════════════════
//  P4 CRUD：6 库手工增 / 查 / 改 / 删（强类型 Form）
//  权限码：
//    novel:my-project :create / :list / :update / :delete
//    novel:my-character :create / :list / :update / :delete
//    novel:my-outline :create / :list / :update / :delete
//    novel:my-chapter :create / :list / :update / :delete
//    novel:my-material :create / :list / :update / :delete
//  后端会在 service 层做 created_by 校验，非本人数据会 6307/6308/6309/6310 拒绝。
// ═══════════════════════════════════════════════════════════════════════

// ────── 项目库 ──────
export const createMyProject = (form: ProjectCreateForm) =>
  request.post('/client/novel/my-projects', form)
export const getMyProject = (id: number) =>
  request.get(`/client/novel/my-projects/${id}`)
export const updateMyProject = (id: number, form: ProjectUpdateForm) =>
  request.put(`/client/novel/my-projects/${id}`, form)
export const deleteMyProject = (id: number) =>
  request.delete(`/client/novel/my-projects/${id}`)

// ────── 角色档案 ──────
export const createMyCharacter = (form: CharacterCreateForm) =>
  request.post('/client/novel/my-characters', form)
export const getMyCharacter = (id: number) =>
  request.get(`/client/novel/my-characters/${id}`)
export const updateMyCharacter = (id: number, form: Partial<CharacterCreateForm>) =>
  request.put(`/client/novel/my-characters/${id}`, form)
export const deleteMyCharacter = (id: number) =>
  request.delete(`/client/novel/my-characters/${id}`)

// ────── 大纲库 ──────
export const createMyOutline = (form: OutlineCreateForm) =>
  request.post('/client/novel/my-outlines', form)
export const getMyOutline = (id: number) =>
  request.get(`/client/novel/my-outlines/${id}`)
export const updateMyOutline = (id: number, form: OutlineUpdateForm) =>
  request.put(`/client/novel/my-outlines/${id}`, form)
export const deleteMyOutline = (id: number) =>
  request.delete(`/client/novel/my-outlines/${id}`)

// ────── 细纲库（P2 Day 1 补漏） ──────
export const createMyChapterOutline = (form: ChapterOutlineCreateForm) =>
  request.post('/client/novel/my-chapter-outlines', form)
export const getMyChapterOutline = (id: number) =>
  request.get(`/client/novel/my-chapter-outlines/${id}`)
export const updateMyChapterOutline = (id: number, form: ChapterOutlineUpdateForm) =>
  request.put(`/client/novel/my-chapter-outlines/${id}`, form)
export const deleteMyChapterOutline = (id: number) =>
  request.delete(`/client/novel/my-chapter-outlines/${id}`)

// ────── 成品库（章节） ──────
export const createMyChapter = (form: ChapterCreateForm) =>
  request.post('/client/novel/my-chapters', form)
export const getMyChapter = (id: number) =>
  request.get(`/client/novel/my-chapters/${id}`)
export const updateMyChapter = (id: number, form: ChapterUpdateForm) =>
  request.put(`/client/novel/my-chapters/${id}`, form)
export const deleteMyChapter = (id: number) =>
  request.delete(`/client/novel/my-chapters/${id}`)

// ────── 素材库 ──────
export const createMyMaterial = (form: MaterialCreateForm) =>
  request.post('/client/novel/my-materials', form)
export const getMyMaterial = (id: number) =>
  request.get(`/client/novel/my-materials/${id}`)
export const updateMyMaterial = (id: number, form: MaterialUpdateForm) =>
  request.put(`/client/novel/my-materials/${id}`, form)
export const deleteMyMaterial = (id: number) =>
  request.delete(`/client/novel/my-materials/${id}`)