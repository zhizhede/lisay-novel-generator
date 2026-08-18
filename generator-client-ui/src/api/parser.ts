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
 *   <li>DELETE /{jobId}    - 软删除任务</li>
 *   <li>GET  /             - 任务列表</li>
 * </ul>
 *
 * <h2>重要：jobId 一律用字符串</h2>
 * <p>后端 {@code novel_parse_job} 主键为自增 {@code BIGINT}（{@code @TableId(AUTO)}），
 * ID 位数不固定（当前从 1 开始累加）。前端统一用 string 类型接收与传递 jobId：
 * 字符串拼接路径，<b>严禁</b>调用 {@code Number(jobId)} 后再拼回路径——
 * 若未来主键改为雪花算法（19 位十进制），Number 转换会丢精度（末位被吞）导致后端查不到。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
import request from './request'

// ──────────── 类型定义 ────────────

/** 解析任务 id —— 一律用 string 接收与传递（novel_parse_job 主键为自增 BIGINT，位数不固定） */
export type JobId = string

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
    /** jobId：后端是自增 Long，前端统一按 string 处理 */
    id: JobId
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
 *
 * <p>返回类型是 {@code string}（novel_parse_job 主键为自增 BIGINT，后端以字符串返回 jobId）。
 * 前端必须按 string 处理：{@code String(returnedJobId)}（axios 已自动转，但 TS 类型明确标注）。</p>
 *
 * <h3>修复 Network Error（2026-08-16）</h3>
 * <p>原代码显式设置 {@code Content-Type: 'multipart/form-data'} <b>缺少 boundary 参数</b>，
 * Spring MultipartResolver 收到请求时无法切分 parts，抛出 400 但被 vite proxy / 浏览器
 * 解释为网络层错误，最终 axios 报 "Network Error"。</p>
 * <p>正确做法：<b>不要</b>显式设置 Content-Type，让 axios 在 transformRequest 中
 * 自动生成 {@code multipart/form-data; boundary=----WebKitFormBoundaryXXXX}。
 * 同时把超时拉到 60s（默认 30s 对 14MB 文件 + multipart 解析 + 落盘偏紧）。</p>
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
  // 修复：projectId 留空时不要 append 'null' 字面量（会被后端 Long 反序列化报错）
  if (form.projectId !== undefined && form.projectId !== null && form.projectId !== 0) {
    data.append('projectId', String(form.projectId))
  }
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
  return request.post<JobId>('/client/parser/parse', data, {
    timeout: 60_000, // 14MB 文件上传 + multipart 解析默认 30s 偏紧
    // [2026-08-19 根因修复] 双保险：显式删除实例级可能存在的 application/json。
    // axios v1 中 header 值为 false 表示"删除该头"。若保留 application/json，
    // axios transformRequest 会把 FormData JSON.stringify(formDataToJSON) 成
    // {"file":{"uid":...}}，后端 @RequestParam MultipartFile 拿不到文件。
    // 删除后浏览器自动生成 multipart/form-data; boundary=...。
    headers: { 'Content-Type': false },
    transformResponse: [
      // 关键：响应体解包策略（2026-08-19 修复 [object Object] 吞错 bug）
      //
      // 之前写法 `String(obj?.data ?? obj)` 有两个致命问题：
      //   1. 业务错误（HTTP 200 + data=null）时 `null ?? obj` 回退整个 Result 对象，
      //      String(对象) = "[object Object]" → request.ts 拦截器读 body.code 时
      //      body 已是字符串 → code===undefined 走成功分支 → 错误被静默吞掉；
      //   2. 前端误报"任务已启动"，实际 job 未创建，列表为空。
      //
      // 现在：
      //   - 成功（code===0 且 data 存在）：保留 Result 对象结构，仅把 data（jobId 自增 Long）
      //     强制转 string，避免 axios 默认 JSON.parse 把 Long 转 Number 丢精度；
      //   - 失败：原样返回 Result 对象，让 request.ts 拦截器能读到 code/message 弹错误。
      (raw) => {
        try {
          const obj = typeof raw === 'string' ? JSON.parse(raw) : raw
          if (obj && typeof obj === 'object' && obj.code === 0 && obj.data != null) {
            return { ...obj, data: String(obj.data) }
          }
          return obj
        } catch {
          return raw
        }
      },
    ],
  })
}

/**
 * 查询解析任务详情。
 */
export function getParseJob(jobId: JobId) {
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
export function submitParseReview(jobId: JobId, instruction: ChapterInstruction) {
  return request.post<string>(`/client/parser/${jobId}/review`, instruction)
}

/**
 * 用户确认（推下一阶段）。
 */
export function confirmParseReview(jobId: JobId) {
  return request.post<void>(`/client/parser/${jobId}/confirm`)
}

/**
 * 软删除解析任务（仅 COMPLETED / FAILED 可删，运行中任务必须先取消或等待完成）。
 *
 * 成功返回时记录已 deleted=1，数据库释放唯一约束 (project_id, file_name, deleted=0)，
 * 同名文件可重新上传。后端同步软删 novel_parse_chapter / novel_parse_character 子表。
 */
export function deleteParseJob(jobId: JobId) {
  return request.delete<void>(`/client/parser/${jobId}`)
}

/**
 * 以章节为单位重试章纲生成（异步）。
 *
 * <p>仅 {@code outlineStatus=3}（失败）的章节可触发。后端立即返回 200，
 * 实际 LLM 调用在 {@code novelParseExecutor} 线程池异步执行。
 * 进度通过 SSE {@code chapter_retry} 事件实时回推：
 * <ul>
 *   <li>STARTED — 状态已重置（status=3 → 0），即将调 LLM</li>
 *   <li>SUCCESS — 章纲生成成功（status=2）</li>
 *   <li>FAILED — 章纲生成仍失败（status=3 + outline_error 已写入）</li>
 *   <li>REJECTED — 校验未通过（章节不存在 / 已成功 / 不属于该任务）</li>
 * </ul>
 * </p>
 *
 * @param jobId     解析任务 id（string 避免 JS Number 精度丢失）
 * @param chapterId 章节 id（number，MyBatis-Plus Long 主键在 chapter 表内通常 < Number.MAX_SAFE_INTEGER）
 * @returns Promise&lt;void&gt; — 后端 HTTP 200 即视为请求已受理
 */
export function retryChapterOutline(jobId: JobId, chapterId: number) {
  return request.post<void>(`/client/parser/${jobId}/chapters/${chapterId}/retry-outline`)
}

// ──────────── SSE 订阅 ────────────

/**
 * SSE 订阅解析事件（含 lastSequenceNo 断线重放）。
 *
 * @param jobId          解析任务 id（必须用 string，避免 JS Number 精度丢失）
 * @param lastSequenceNo 客户端最后接收的 sequenceNo（0 表示全量重放）
 * @param onEvent        事件回调
 * @param onError        错误回调
 * @returns AbortController（用于断开）
 */
export function streamParse(
  jobId: JobId,
  lastSequenceNo: number,
  onEvent: (evt: ParseSseEvent) => void,
  onError: (err: Error) => void,
): () => void {
  const ctrl = new AbortController()
  fetch(`/api/client/parser/${jobId}/stream?lastSequenceNo=${lastSequenceNo}`, {
    method: 'GET',
    headers: {
      Accept: 'text/event-stream',
      // 兼容新旧 key：stores/user.ts 实际存 'token'，旧代码读 'client_token'
      Authorization: `Bearer ${localStorage.getItem('token') || localStorage.getItem('client_token') || ''}`,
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
