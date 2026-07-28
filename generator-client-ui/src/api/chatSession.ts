import request from './request'

/**
 * ChatSession + ChatMessage 持久化 API（P3 Day 3 client-ui，2026-07-29）。
 *
 * <p>对接 ai_chat_session / ai_chat_message 表（init-130-ai-chat-tables.sql）。
 *
 * <p>响应拦截器已解包（{@code return data ?? response.data}），
 * 调用方直接拿业务 VO 字段，不写 {@code .data.xxx}。
 */

// ============ 类型 ============

export interface ChatSessionVO {
  id: number
  title: string
  summary?: string
  modelCode: string
  messageCount: number
  lastMessageAt: string
  status: number
  createTime: string
}

export interface ChatSessionListItemVO {
  id: number
  title: string
  modelCode: string
  messageCount: number
  lastMessageAt: string
}

export interface ChatMessageVO {
  id: number
  sessionId: number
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

/** 创建会话（服务端持久化，返回 sessionId）。 */
export function createSession(modelCode: string, title?: string): Promise<ChatSessionVO> {
  return request.post('/client/ai/chat/session', { modelCode, title })
}

/** 拉取当前用户最近的会话列表（侧边栏）。 */
export function listSessions(): Promise<ChatSessionListItemVO[]> {
  return request.get('/client/ai/chat/session')
}

/** 软删除会话。 */
export function deleteSession(id: number): Promise<void> {
  return request.delete(`/client/ai/chat/session/${id}`)
}

/** 拉取会话的所有消息（按时间序）。 */
export function listMessages(sessionId: number): Promise<ChatMessageVO[]> {
  return request.get(`/client/ai/chat/message/${sessionId}`)
}