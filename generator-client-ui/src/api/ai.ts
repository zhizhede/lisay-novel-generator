import request from './request'

/**
 * Client 端 AI 模块 API（P3-now 2026-07-29）。
 *
 * <p>包含：模型列表 + 通用对话调用。
 *
 * <p>注意：响应拦截器已解包（{@code return data ?? response.data}），
 * 调用方直接拿业务 VO 字段，不写 {@code .data.xxx}。
 */

// ============ 类型定义 ============

export interface AiModelVO {
  id: number
  modelCode: string
  modelName: string
  providerCode: string
  modelType: string  // CHAT / EMBED / RERANK / VISION
  maxTokens?: number
  priority?: number
  temperature?: number
  topP?: number
  status: number
  isDefault?: boolean
  scopeType: number  // 0=全局 / 1=用户私有
  ownerUserId?: number
  providerApiKeyMasked?: string
}

export interface ChatInvokeForm {
  modelId?: number  // null → 用默认 Model
  systemPrompt?: string
  userInput: string
  temperature?: number
  maxTokens?: number
  /** 关联的 ChatSession ID（string，避免 JS Number 精度丢失）；null → 不持久化 */
  sessionId?: string
}

export interface ChatInvokeVO {
  content: string
  usedModel: string
  promptTokens: number
  completionTokens: number
  totalTokens: number
  latencyMs: number
  responseId?: string
  finishReason?: string
}

// ============ API 调用 ============

/**
 * 拉取当前用户可见的 Model 列表（全局只读 + 本人私有可编辑）。
 *
 * <p>前端"AI 对话实验室"模型选择器数据源。
 */
export function listModels(): Promise<AiModelVO[]> {
  return request.get('/client/ai/model')
}

/**
 * 通用 AI 对话调用（仿照豆包对话框测试用）。
 *
 * @param form { modelId?, systemPrompt?, userInput, temperature?, maxTokens? }
 * @returns ChatInvokeVO 含 content / usedModel / tokens / latencyMs 等
 */
export function chatInvoke(form: ChatInvokeForm): Promise<ChatInvokeVO> {
  return request.post('/client/ai/chat/invoke', form)
}