/**
 * 模板库 / 模板化生成 API（5 个库共用：素材库 / 大纲库 / 模板库 / skill库 / 成品库）。
 *
 * <p>统一抽象 "Skill 选择 + 用户输入 → 后端生成端点 → 返回结果" 的工作流。
 *
 * <p><b>P4 D-14 起全部走 token 级 SSE 流式</b>，4 个生成端点：
 * <ul>
 *   <li>{@code POST /api/admin/novel/outline/generate-stream}</li>
 *   <li>{@code POST /api/admin/novel/chapter-outline/generate-stream}</li>
 *   <li>{@code POST /api/admin/novel/chapter/generate-stream}</li>
 *   <li>{@code POST /api/admin/novel/material/generate-stream}</li>
 *   <li>{@code POST /api/admin/novel/character-profile/generate-stream}（5 层事件流）</li>
 * </ul>
 */
import request from './request'

// ──────────── 5 种生成类型的入参 / 出参 ────────────

/** 通用生成入参（5 种类型共用）。 */
export interface TemplateGenerateForm {
  /** 选用的 Skill code（必填，决定系统提示词）。 */
  skillCode: string
  /** 业务目标 ID（projectId / chapterId / ...，按 kind 决定）。 */
  targetId: number
  /** 用户输入（主题 / 关键词 / 上下文，组装到 user prompt）。 */
  userInput: string
  /** 模板骨架 code（v1-full / v1-simple / v1-lite ...）。 */
  skeletonCode?: string
  /** 透传给后端的扩展参数（如 temperature / maxTokens / 题材 / 视角 / material category）。 */
  extra?: Record<string, unknown>
}

/** 流式事件统一格式。 */
export interface StreamEvent {
  type: 'delta' | 'done' | 'error'
  /** delta 事件：本帧增量文本 */
  text?: string
  /** delta 事件：截至目前的累计文本（便于 UI 直接渲染） */
  accumulated?: string
  /** done 事件：落库后的实体 ID */
  entityId?: number
  /** done 事件：元数据（字数 / tokens / versionId 等） */
  meta?: Record<string, unknown>
  /** error 事件：错误信息 */
  message?: string
}

/**
 * 流式订阅通用 helper（fetch + ReadableStream 解析 SSE）。
 *
 * <p>前端不能直接用 EventSource（仅支持 GET 且不能自定义 header / body），
 * 故用 fetch + ReadableStream 手工解析 SSE 协议。
 *
 * @param url      端点 URL
 * @param form     请求体
 * @param onEvent  每个 SSE 事件回调
 * @param onError  错误回调（含 fetch 失败 / 后端 error 事件）
 * @returns abort 函数
 */
function streamPost(
  url: string,
  form: TemplateGenerateForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
): () => void {
  const ctrl = new AbortController()
  // axios baseURL 已经带 /api，所以前端调 /admin/...
  fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(form),
    signal: ctrl.signal,
    credentials: 'include',
  })
    .then(async (resp) => {
      if (!resp.ok || !resp.body) {
        throw new Error(`HTTP ${resp.status}`)
      }
      const reader = resp.body.getReader()
      const decoder = new TextDecoder('utf-8')
      let buffer = ''
      // eslint-disable-next-line no-constant-condition
      while (true) {
        const { done, value } = await reader.read()
        if (done) break
        buffer += decoder.decode(value, { stream: true })
        // SSE 事件以空行分隔
        let idx
        // eslint-disable-next-line no-cond-assign
        while ((idx = buffer.indexOf('\n\n')) !== -1) {
          const raw = buffer.slice(0, idx)
          buffer = buffer.slice(idx + 2)
          // event: 标记（事件名）
          let eventName = 'message'
          // data: 真正的 JSON 负载
          const dataLines: string[] = []
          for (const line of raw.split('\n')) {
            if (line.startsWith('event:')) eventName = line.slice(6).trim()
            else if (line.startsWith('data:')) dataLines.push(line.slice(5).trim())
          }
          const data = dataLines.join('')
          if (!data) continue
          try {
            const payload = JSON.parse(data)
            const evt: StreamEvent = { type: (eventName as StreamEvent['type']), ...payload }
            onEvent(evt)
          } catch {
            /* 非 JSON 行忽略 */
          }
        }
      }
    })
    .catch((err) => {
      if (err.name !== 'AbortError') onError(err as Error)
    })

  return () => ctrl.abort()
}

// ──────────── 4 个流式端点封装 ────────────

export function generateOutlineStreamed(
  form: TemplateGenerateForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
) {
  return streamPost('/admin/novel/outline/generate-stream', form, onEvent, onError)
}

export function generateChapterOutlineStreamed(
  form: TemplateGenerateForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
) {
  return streamPost('/admin/novel/chapter-outline/generate-stream', form, onEvent, onError)
}

export function generateChapterStreamed(
  form: TemplateGenerateForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
) {
  return streamPost('/admin/novel/chapter/generate-stream', form, onEvent, onError)
}

export function generateMaterialStreamed(
  form: TemplateGenerateForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
) {
  return streamPost('/admin/novel/material/generate-stream', form, onEvent, onError)
}

// ──────────── P4 D-16: 4 个 resume 端点 ────────────

/**
 * Resume 请求入参（比 TemplateGenerateForm 多 accumulated + resumeToken）。
 */
export interface ResumeForm extends TemplateGenerateForm {
  accumulated: string
  resumeToken: string
}

/**
 * 计算 resume token（与服务端 StreamedGenerationService.computeResumeToken 规则一致）。
 *
 * <p>规则：{@code SHA-256(targetId + ":" + skillCode + ":" + accumulated.length)}
 */
export async function computeResumeToken(
  targetId: number,
  skillCode: string,
  accumulated: string,
): Promise<string> {
  const raw = `${targetId}:${skillCode}:${accumulated.length}`
  const enc = new TextEncoder().encode(raw)
  const buf = await crypto.subtle.digest('SHA-256', enc)
  return Array.from(new Uint8Array(buf))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('')
}

export function resumeOutlineStreamed(
  form: ResumeForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
) {
  return streamPost('/admin/novel/outline/resume-stream', form, onEvent, onError)
}

export function resumeChapterOutlineStreamed(
  form: ResumeForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
) {
  return streamPost('/admin/novel/chapter-outline/resume-stream', form, onEvent, onError)
}

export function resumeChapterStreamed(
  form: ResumeForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
) {
  return streamPost('/admin/novel/chapter/resume-stream', form, onEvent, onError)
}

export function resumeMaterialStreamed(
  form: ResumeForm,
  onEvent: (evt: StreamEvent) => void,
  onError: (err: Error) => void,
) {
  return streamPost('/admin/novel/material/resume-stream', form, onEvent, onError)
}

// ──────────── 角色档案 5 层事件流（P4 D-15：token 级流式） ────────────

/**
 * 角色档案 SSE 事件（P4 D-15 起全部走 token 级流式，复用统一 {@code LlmClient.streamChat}）。
 *
 * <p>事件类型：
 * <ul>
 *   <li>{@code layer_start}  - 第 N 层开始</li>
 *   <li>{@code delta}        - 第 N 层 token 增量（payload: { layer, text, accumulated }）</li>
 *   <li>{@code layer_done}   - 第 N 层完成（payload.json 为完整 JSON）</li>
 *   <li>{@code layer_failed} - 第 N 层失败（payload.error 或 payload.violations）</li>
 *   <li>{@code done}         - 全部完成（payload.status: COMPLETE/PARTIAL/FAILED）</li>
 * </ul>
 */
export interface ProfileStreamEvent {
  layer: number
  type: 'layer_start' | 'delta' | 'layer_done' | 'layer_failed' | 'done' | 'error'
  /** delta 事件：本帧增量文本（3-6 字符） */
  text?: string
  /** delta 事件：截至目前的累计文本 */
  accumulated?: string
  /** layer_done / done / layer_failed 事件：附加数据 */
  payload?: Record<string, unknown>
}

export function generateCharacterProfileStreamed(
  form: TemplateGenerateForm,
  onEvent: (evt: ProfileStreamEvent) => void,
  onError: (err: Error) => void,
): () => void {
  const url = '/admin/novel/character-profile/generate-stream'
  const ctrl = new AbortController()

  fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(form),
    signal: ctrl.signal,
    credentials: 'include',
  })
    .then(async (resp) => {
      if (!resp.ok || !resp.body) {
        throw new Error(`HTTP ${resp.status}`)
      }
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
          const dataLine = raw
            .split('\n')
            .filter((l) => l.startsWith('data:'))
            .map((l) => l.slice(5).trim())
            .join('')
          if (!dataLine) continue
          try {
            onEvent(JSON.parse(dataLine) as ProfileStreamEvent)
          } catch {
            /* 非 JSON 行忽略 */
          }
        }
      }
    })
    .catch((err) => {
      if (err.name !== 'AbortError') onError(err as Error)
    })

  return () => ctrl.abort()
}

// ──────────── 模板库管理（character-profile skeleton 等） ────────────

export interface TemplateItem {
  code: string
  name: string
  category: 'character-profile' | 'worldview' | 'project'
  variant: 'full' | 'simple' | 'lite' | 'layer1' | 'layer2' | 'layer3' | 'layer4' | 'layer5'
  content: string
  fieldCount: number
}

const templateModules = import.meta.glob<string>(
  ['../assets/templates/**/*.json', '../assets/schema/**/*.json'],
  { eager: true, query: '?raw', import: 'default' },
)

const VARIANT_MAP: Record<string, TemplateItem['variant']> = {
  'v1-full': 'full',
  'v1-simple': 'simple',
  'v1-lite': 'lite',
  'v1-layer1': 'layer1',
  'v1-layer2': 'layer2',
  'v1-layer3': 'layer3',
  'v1-layer4': 'layer4',
  'v1-layer5': 'layer5',
}

const CATEGORY_LABEL: Record<TemplateItem['category'], string> = {
  'character-profile': '角色档案',
  worldview: '世界观',
  project: '项目档案',
}

export function listTemplates(): TemplateItem[] {
  const out: TemplateItem[] = []
  for (const [path, raw] of Object.entries(templateModules)) {
    const m = path.match(/\/([^/]+)\/(v\d+-(?:full|simple|lite|layer\d))\.json$/i)
    if (!m) continue
    const category = m[1] as TemplateItem['category']
    const variantKey = m[2].toLowerCase()
    const variant = VARIANT_MAP[variantKey]
    if (!variant) continue
    const content = raw as unknown as string
    let fieldCount = 0
    try {
      const parsed = JSON.parse(content)
      if (parsed && typeof parsed === 'object') {
        fieldCount = countLeafFields(parsed)
      }
    } catch {
      /* 解析失败保留 0 */
    }
    out.push({
      code: `${category}/${variantKey}`,
      name: `${CATEGORY_LABEL[category]} · ${variantKey.toUpperCase()}`,
      category,
      variant,
      content,
      fieldCount,
    })
  }
  return out.sort((a, b) => a.code.localeCompare(b.code))
}

function countLeafFields(obj: any, depth = 0): number {
  if (depth > 8) return 0
  if (obj === null || obj === undefined) return 1
  if (Array.isArray(obj)) return obj.reduce((s, v) => s + countLeafFields(v, depth + 1), 0)
  if (typeof obj === 'object') {
    return Object.values(obj).reduce((s, v) => s + countLeafFields(v, depth + 1), 0)
  }
  return 1
}

export function listTemplatesByCategory(category: TemplateItem['category']): TemplateItem[] {
  return listTemplates().filter((t) => t.category === category)
}

export function getTemplateByCode(code: string): TemplateItem | undefined {
  return listTemplates().find((t) => t.code === code)
}