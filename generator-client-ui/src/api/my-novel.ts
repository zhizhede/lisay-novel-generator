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
  fetch(url, {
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