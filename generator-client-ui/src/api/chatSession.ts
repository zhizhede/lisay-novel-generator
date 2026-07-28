import request from './request'

/**
 * ChatSession + ChatMessage 持久化 API（P3 Day 3 client-ui，2026-07-29）。
 *
 * <p>对接 ai_chat_session / ai_chat_message 表（init-130-ai-chat-tables.sql）。
 *
 * <h3>关键设计：id 用 string 而非 number</h3>
 * <p>后端雪花 ID 是 19 位数字（如 2082167660920442881），超过 JS Number 最大安全整数
 * （2^53-1 ≈ 9×10^15）。如果前端用 number 接，精度丢失导致后端查不到记录。
 * <p>所以：{@code id} 全部用 string 传输，全程 toString()。
 *
 * <p>响应拦截器已解包（{@code return data ?? response.data}），
 * 调用方直接拿业务 VO 字段，不写 {@code .data.xxx}。
 */

// ============ 类型 ============

export interface ChatSessionVO {
  /** session id（string，避免 JS Number 精度丢失） */
  id: string
  title: string
  summary?: string
  modelCode: string
  messageCount: number
  lastMessageAt: string
  status: number
  createTime: string
}

export interface ChatSessionListItemVO {
  id: string
  title: string
  modelCode: string
  messageCount: number
  lastMessageAt: string
}

export interface ChatMessageVO {
  id: string
  sessionId: string
  role: 'user' | 'assistant' | 'system' | 'tool'
  content: string
  toolName?: string
  toolCalls?: string
  usedModel?: string
  totalTokens?: number
  latencyMs?: number
  finishReason?: string
  errorMessage?: string
  createTime: string
}

// ============ API 调用 ============

/**
 * 创建会话（服务端持久化，返回 sessionId）。
 *
 * <p>注意：id 转 string（避免 Number 精度丢失）。
 */
export async function createSession(modelCode: string, title?: string): Promise<ChatSessionVO> {
  const raw = await request.post('/client/ai/chat/session', { modelCode, title }) as ChatSessionVO
  return { ...raw, id: String(raw.id) }
}

/**
 * 拉取当前用户最近的会话列表（侧边栏）。
 */
export async function listSessions(): Promise<ChatSessionListItemVO[]> {
  const raw = (await request.get('/client/ai/chat/session')) as ChatSessionListItemVO[]
  return (raw ?? []).map((s) => ({ ...s, id: String(s.id) }))
}

/**
 * 软删除会话。
 */
export function deleteSession(id: string): Promise<void> {
  return request.delete(`/client/ai/chat/session/${id}`)
}

/**
 * 拉取会话的所有消息（按时间序）。
 */
export async function listMessages(sessionId: string): Promise<ChatMessageVO[]> {
  const raw = (await request.get(`/client/ai/chat/message/${sessionId}`)) as ChatMessageVO[]
  return (raw ?? []).map((m) => ({
    ...m,
    id: String(m.id),
    sessionId: String(m.sessionId),
  }))
}