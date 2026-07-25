import request from './request'

// ────────── VO ──────────

export interface AiProviderVO {
  id: number
  providerCode: string
  baseUrl: string
  apiKey: string // 后端永远返回脱敏（sk-***xxxx）
  defaultModel?: string
  timeoutMillis?: number
  status: number
  remark?: string
  scopeType: number // 0=GLOBAL 1=USER
  ownerUserId: number
  createTime?: string
  updateTime?: string
}

export interface AiModelVO {
  id: number
  modelCode: string
  modelName: string
  providerCode: string
  modelType: 'CHAT' | 'EMBED' | 'RERANK' | 'VISION'
  maxTokens?: number
  priority?: number
  extraParams?: Record<string, unknown>
  status: number
  isDefault: boolean
  remark?: string
  scopeType: number
  ownerUserId: number
  createTime?: string
  updateTime?: string
}

export interface ConnectivityTestResultVO {
  success: boolean
  httpStatus: number
  responseSnippet?: string
  errorMessage?: string
  errorCode?: number
  latencyMillis: number
  usedModelCode: string
  usedProviderCode: string
  testedAt: string
}

// ────────── Form ──────────

export interface AiProviderFormReq {
  providerCode?: string
  baseUrl: string
  apiKey: string // 编辑留空=不改
  defaultModel?: string
  timeoutMillis?: number
  status?: number
  remark?: string
}

export interface AiModelFormReq {
  modelCode?: string
  modelName: string
  providerCode: string
  modelType: 'CHAT' | 'EMBED' | 'RERANK' | 'VISION'
  maxTokens?: number
  priority?: number
  extraParams?: Record<string, unknown>
  status?: number
  isDefault?: boolean
  remark?: string
}

// ────────── Provider ──────────

export function listMyProviders() {
  return request.get<AiProviderVO[], AiProviderVO[]>('/client/ai/provider')
}

export function getMyProvider(providerCode: string) {
  return request.get<AiProviderVO, AiProviderVO>(
    `/client/ai/provider/${encodeURIComponent(providerCode)}`,
  )
}

export function createMyProvider(data: AiProviderFormReq) {
  return request.post<number, number>('/client/ai/provider', data)
}

export function updateMyProvider(providerCode: string, data: AiProviderFormReq) {
  return request.put<boolean, boolean>(
    `/client/ai/provider/${encodeURIComponent(providerCode)}`,
    data,
  )
}

export function deleteMyProvider(providerCode: string) {
  return request.delete<boolean, boolean>(
    `/client/ai/provider/${encodeURIComponent(providerCode)}`,
  )
}

// ────────── Model ──────────

export function listMyModels() {
  return request.get<AiModelVO[], AiModelVO[]>('/client/ai/model')
}

export function createMyModel(data: AiModelFormReq) {
  return request.post<number, number>('/client/ai/model', data)
}

export function updateMyModel(modelCode: string, data: AiModelFormReq) {
  return request.put<boolean, boolean>(
    `/client/ai/model/${encodeURIComponent(modelCode)}`,
    data,
  )
}

export function deleteMyModel(modelCode: string) {
  return request.delete<boolean, boolean>(
    `/client/ai/model/${encodeURIComponent(modelCode)}`,
  )
}

export function testMyModel(modelId: number) {
  return request.post<ConnectivityTestResultVO, ConnectivityTestResultVO>(
    `/client/ai/model/${modelId}/test`,
  )
}