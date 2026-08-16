/**
 * Client 端"我的"5 库 API（projects / characters / outlines / chapter-outlines / chapters / materials）。
 *
 * <p>后端 {@code /api/client/novel/*} 自动按 created_by 过滤，只返回当前用户的数据。
 */
import request from './request'

/** 通用 PageResp 解包 */
export interface PageResp<T> {
  records: T[]
  total: number
  current: number
  size: number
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

/** Generation 入参 */
export interface GenerationForm {
  skillCode: string
  targetId: number
  userInput: string
  skeletonCode?: string
  extra?: Record<string, unknown>
}

// ──────────── 6 个 list 端点（不分页封装；后端已分页） ────────────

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

// ──────────── 4 个 generate-stream 端点（SSE） ────────────

function streamPost(
  url: string,
  form: GenerationForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
): () => void {
  const ctrl = new AbortController()
  // 注意：原生 fetch 不走 axios baseURL='/api'，必须手动补前缀，让 vite proxy 转发到后端
  // 之前 4 个调用点都漏了 /api，导致 404 + Content-Length: 0
  const fullUrl = url.startsWith('/api/') ? url : `/api${url.startsWith('/') ? url : '/' + url}`
  fetch(fullUrl, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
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

// ──────────── Template 选择器 stub（P4 待实现） ────────────
//
// TemplateGenerateDialog.vue 依赖 listTemplates + TemplateItem。后端的"模板列表"端点
// 暂未实现（P4 阶段工作），这里提供空 stub 让模块可以正常加载：
// - listTemplates() 立即 resolve 空数组
// - TemplateItem 是空接口（dialog 不会渲染任何选项）
//
// 后端真正实现后，替换这两个 stub 为真实调用即可。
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
//  P4 CRUD：6 库手工增 / 查 / 改 / 删（与 ClientNovelController 端点对齐）
//  权限码：
//    novel:my-project :create / :list / :update / :delete
//    novel:my-character :create / :list / :update / :delete
//    novel:my-outline :create / :list / :update / :delete
//    novel:my-chapter :create / :list / :update / :delete
//    novel:my-material :create / :list / :update / :delete
//  后端会在 service 层做 created_by 校验，非本人数据会 6307/6308/6309/6310 拒绝。
// ═══════════════════════════════════════════════════════════════════════

// ────── 项目库 ──────
export const createMyProject = (form: any) =>
  request.post('/client/novel/my-projects', form)
export const getMyProject = (id: number) =>
  request.get(`/client/novel/my-projects/${id}`)
export const updateMyProject = (id: number, form: any) =>
  request.put(`/client/novel/my-projects/${id}`, form)
export const deleteMyProject = (id: number) =>
  request.delete(`/client/novel/my-projects/${id}`)

// ────── 角色档案 ──────
export const createMyCharacter = (form: any) =>
  request.post('/client/novel/my-characters', form)
export const getMyCharacter = (id: number) =>
  request.get(`/client/novel/my-characters/${id}`)
export const updateMyCharacter = (id: number, form: any) =>
  request.put(`/client/novel/my-characters/${id}`, form)
export const deleteMyCharacter = (id: number) =>
  request.delete(`/client/novel/my-characters/${id}`)

// ────── 大纲库 ──────
export const createMyOutline = (form: any) =>
  request.post('/client/novel/my-outlines', form)
export const getMyOutline = (id: number) =>
  request.get(`/client/novel/my-outlines/${id}`)
export const updateMyOutline = (id: number, form: any) =>
  request.put(`/client/novel/my-outlines/${id}`, form)
export const deleteMyOutline = (id: number) =>
  request.delete(`/client/novel/my-outlines/${id}`)

// ────── 成品库（章节） ──────
export const createMyChapter = (form: any) =>
  request.post('/client/novel/my-chapters', form)
export const getMyChapter = (id: number) =>
  request.get(`/client/novel/my-chapters/${id}`)
export const updateMyChapter = (id: number, form: any) =>
  request.put(`/client/novel/my-chapters/${id}`, form)
export const deleteMyChapter = (id: number) =>
  request.delete(`/client/novel/my-chapters/${id}`)

// ────── 素材库 ──────
export const createMyMaterial = (form: any) =>
  request.post('/client/novel/my-materials', form)
export const getMyMaterial = (id: number) =>
  request.get(`/client/novel/my-materials/${id}`)
export const updateMyMaterial = (id: number, form: any) =>
  request.put(`/client/novel/my-materials/${id}`, form)
export const deleteMyMaterial = (id: number) =>
  request.delete(`/client/novel/my-materials/${id}`)