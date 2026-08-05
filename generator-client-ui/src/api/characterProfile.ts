/**
 * 角色档案生成 API 包（P4 D-10/D-11/D-13）。
 *
 * - generateProfileStream: 发起 SSE 流式生成
 * - parseSseStream: 解析 SSE event 流为 typed event
 */
import request from '@/api/request'

export type BlankPermission = 'CORE_LOCKED_SURFACE_LIMITED' | 'CORE_ANCHORED_SURFACE_OPEN'
export type CoreType = 'STATIC' | 'EVOLVING'
export type Level = 'L1' | 'L2' | 'L3' | 'L4'
export type FinalStatus = 'COMPLETE' | 'PARTIAL' | 'FAILED'

export interface CharacterProfileStreamRequest {
  characterConcept: string
  blankPermission: BlankPermission
  coreType?: CoreType
  level?: Level
  workOrigin?: string
  projectId?: number
}

export interface FailedLayer {
  layerNo: number
  layerCode: string
  errorMessage: string
  violations?: string[]
}

export interface SseLayerStartEvent {
  layerNo: number
  skillCode: string
  outputKey: string
}

export interface SseLayerDoneEvent {
  layerNo: number
  skillCode: string
  json: string
}

export interface SseLayerFailedEvent {
  layerNo: number
  skillCode: string
  violations?: string[]
  error?: string
}

export interface SseDoneEvent {
  status: FinalStatus
  generatedCount: number
  totalLayers: number
  failedCount: number
}

export type SseEvent =
  | { type: 'layer_start'; data: SseLayerStartEvent }
  | { type: 'layer_done'; data: SseLayerDoneEvent }
  | { type: 'layer_failed'; data: SseLayerFailedEvent }
  | { type: 'done'; data: SseDoneEvent }

export interface GenerateStreamHandlers {
  onLayerStart?: (e: SseLayerStartEvent) => void
  onLayerDone?: (e: SseLayerDoneEvent) => void
  onLayerFailed?: (e: SseLayerFailedEvent) => void
  onDone?: (e: SseDoneEvent) => void
  onError?: (err: Error) => void
}

/**
 * 通过 fetch + ReadableStream 解析 SSE event 流。
 *
 * <p>EventSource 默认不支持 POST + Body，所以用 fetch 实现。
 *
 * @returns close() 函数用于主动取消流
 */
export function generateProfileStream(
  body: CharacterProfileStreamRequest,
  handlers: GenerateStreamHandlers,
): () => void {
  const token = localStorage.getItem('token')
  const ctrl = new AbortController()

  fetch('/api/client/novel/character-profile/generate-stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify(body),
    signal: ctrl.signal,
  })
    .then(async (resp) => {
      if (!resp.ok || !resp.body) {
        handlers.onError?.(new Error(`HTTP ${resp.status}`))
        return
      }
      const reader = resp.body.getReader()
      const decoder = new TextDecoder('utf-8')
      let buffer = ''
      let currentEvent = 'message'

      while (true) {
        const { value, done } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        // SSE 以 \n\n 分隔事件
        let idx
        while ((idx = buffer.indexOf('\n\n')) !== -1) {
          const raw = buffer.slice(0, idx)
          buffer = buffer.slice(idx + 2)
          // 解析该块内的 event: / data: 行
          let evt = 'message'
          let data = ''
          for (const line of raw.split('\n')) {
            if (line.startsWith(':')) continue
            if (line.startsWith('event:')) evt = line.slice(6).trim()
            else if (line.startsWith('data:')) data += line.slice(5).trim()
          }
          if (!data) continue
          try {
            const parsed = JSON.parse(data)
            switch (evt) {
              case 'layer_start':
                handlers.onLayerStart?.(parsed)
                break
              case 'layer_done':
                handlers.onLayerDone?.(parsed)
                break
              case 'layer_failed':
                handlers.onLayerFailed?.(parsed)
                break
              case 'done':
                handlers.onDone?.(parsed)
                break
            }
          } catch (e) {
            handlers.onError?.(e as Error)
          }
        }
      }
      void currentEvent // unused linter suppress
    })
    .catch((err) => {
      if (err.name !== 'AbortError') handlers.onError?.(err)
    })

  return () => ctrl.abort()
}

export default { generateProfileStream }