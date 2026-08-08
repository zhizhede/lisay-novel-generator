/**
 * 小说解析 API（M2.8）
 *
 * <p>后端 {@code /api/client/parser/*} 提供：
 * <ul>
 *   <li>POST /parse        - 上传 TXT 启动解析（multipart）</li>
 *   <li>GET  /{jobId}      - 查询任务详情</li>
 *   <li>GET  /{jobId}/stream - SSE 订阅（含 lastSequenceNo 断线重放）</li>
 *   <li>POST /{jobId}/review  - 提交审核指令（MERGE / SPLIT / RENAME / DELETE / APPROVE）</li>
 *   <li>POST /{jobId}/confirm - 用户确认（推下一阶段）</li>
 *   <li>GET  /             - 任务列表</li>
 * </ul>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
import request from './request'

// ──────────── 类型定义 ────────────

/** 解析任务阶段 */
export type ParseStage =
  | 'PENDING' | 'UPLOADED' | 'CHAPTER_SPLIT' | 'REVIEW_WAITING'
  | 'CHAPTER_OUTLINE' | 'CHARACTER_EXTRACT' | 'BOOK_OUTLINE'
  | 'COMPLETED' | 'FAILED'

/** 审核指令类型 */
export type ChapterInstructionType =
  | 'APPROVE' | 'MERGE' | 'SPLIT' | 'RENAME' | 'DELETE'

/** 审核指令 */
export interface ChapterInstruction {
  type: ChapterInstructionType
  chapterIds: number[]
  newTitle?: string
  splitPoint?: string
  remark?: string
}

/** 解析任务详情 */
export interface ParseJobDetail {
  job: {
    id: number
    projectId: number
    fileName: string
    fileSize: number
    fileEncoding: string
    totalChapters: number
    totalCharacters: number
    stage: ParseStage
    status: number
    startTime?: string
    endTime?: string
    errorCode?: string
    errorMessage?: string
  }
  chapters?: Array<{
    id: number
    chapterIndex: number
    chapterTitle: string
    charCount: number
    outlineStatus: number
    outlineContent?: string
    outlineId?: number
    reviewStatus: number
  }>
  characters?: Array<{
    id: number
    characterName: string
    importance: number
    isProtagonist: number
    description?: string
    materialId?: number
  }>
  progress?: number
  currentStage?: string
  currentChapterIndex?: number
}

/** SSE 事件 payload */
export interface ParseSseEvent {
  sequenceNo: number
  event: string
  payload: {
    total?: number
    current?: number
    message?: string
    chapterIndex?: number
    status?: string
    deadline?: string
    action?: string
    errorCode?: string
    errorMessage?: string
    stats?: Record<string, unknown>
    [key: string]: unknown
  }
}

// ──────────── API 调用 ────────────

/**
 * 上传 TXT 启动解析。
 */
export function uploadParse(form: {
  file: File
  projectId: number
  createProject?: boolean
  projectName?: string
  llmModelId?: number
  maxChapters?: number
  reviewTimeoutSeconds?: number
  enableRag?: boolean
}) {
  const data = new FormData()
  data.append('file', form.file)
  data.append('projectId', String(form.projectId))
  if (form.createProject !== undefined) {
    data.append('createProject', String(form.createProject))
  }
  if (form.projectName) data.append('projectName', form.projectName)
  if (form.llmModelId) data.append('llmModelId', String(form.llmModelId))
  if (form.maxChapters) data.append('maxChapters', String(form.maxChapters))
  if (form.reviewTimeoutSeconds) {
    data.append('reviewTimeoutSeconds', String(form.reviewTimeoutSeconds))
  }
  if (form.enableRag !== undefined) {
    data.append('enableRag', String(form.enableRag))
  }
  return request.post<number>('/client/parser/parse', data, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}

/**
 * 查询解析任务详情。
 */
export function getParseJob(jobId: number) {
  return request.get<ParseJobDetail>(`/client/parser/${jobId}`)
}

/**
 * 任务列表。
 */
export function listParseJobs(params: {
  projectId?: number
  page?: number
  size?: number
}) {
  return request.get<ParseJobDetail[]>('/client/parser', { params })
}

/**
 * 提交审核指令。
 */
export function submitParseReview(jobId: number, instruction: ChapterInstruction) {
  return request.post<string>(`/client/parser/${jobId}/review`, instruction)
}

/**
 * 用户确认（推下一阶段）。
 */
export function confirmParseReview(jobId: number) {
  return request.post<void>(`/client/parser/${jobId}/confirm`)
}

// ──────────── SSE 订阅 ────────────

/**
 * SSE 订阅解析事件（含 lastSequenceNo 断线重放）。
 *
 * @param jobId          解析任务 id
 * @param lastSequenceNo 客户端最后接收的 sequenceNo（0 表示全量重放）
 * @param onEvent        事件回调
 * @param onError        错误回调
 * @returns AbortController（用于断开）
 */
export function streamParse(
  jobId: number,
  lastSequenceNo: number,
  onEvent: (evt: ParseSseEvent) => void,
  onError: (err: Error) => void,
): () => void {
  const ctrl = new AbortController()
  fetch(`/api/client/parser/${jobId}/stream?lastSequenceNo=${lastSequenceNo}`, {
    method: 'GET',
    headers: {
      Accept: 'text/event-stream',
      Authorization: `Bearer ${localStorage.getItem('client_token') || ''}`,
    },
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
            const payload = JSON.parse(data) as ParseSseEvent
            // SseStreamSupport.sendEvent 已经包了 {sequenceNo, event, payload}
            onEvent({ ...payload, event: payload.event || eventName })
          } catch (err) {
            console.warn('[streamParse] SSE 数据解析失败:', data, err)
          }
        }
      }
    })
    .catch((err) => {
      if (err.name !== 'AbortError') onError(err as Error)
    })
  return () => ctrl.abort()
}