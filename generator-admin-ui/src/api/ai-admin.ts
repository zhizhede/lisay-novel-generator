import request from './request'

// ────────── VO ──────────

export interface AiProviderVO {
  id: number
  providerCode: string
  baseUrl: string
  apiKey: string // 后端永远返回脱敏（sk-***xxxx）
  defaultModel?: string
  timeoutMillis?: number
  status: number // 1=启用 0=禁用
  remark?: string
  scopeType: number // 0=GLOBAL 1=USER
  ownerUserId: number // 0
  createTime?: string
  updateTime?: string
  createdBy?: string
  updatedBy?: string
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

// ────────── Page ──────────

export interface PageResp<T> {
  current: number
  size: number
  total: number
  records: T[]
}

// ────────── Provider 接口 ──────────

export function pageProviders(keyword: string, pageNum: number, pageSize: number) {
  return request.get<PageResp<AiProviderVO>, PageResp<AiProviderVO>>('/admin/ai/provider/page', {
    params: { keyword, pageNum, pageSize },
  })
}

export function getProvider(providerCode: string) {
  return request.get<AiProviderVO, AiProviderVO>(`/admin/ai/provider/${encodeURIComponent(providerCode)}`)
}

export function createProvider(data: AiProviderFormReq) {
  return request.post<number, number>('/admin/ai/provider', data)
}

export function updateProvider(providerCode: string, data: AiProviderFormReq) {
  return request.put<boolean, boolean>(
    `/admin/ai/provider/${encodeURIComponent(providerCode)}`,
    data,
  )
}

export function updateProviderStatus(providerCode: string, status: number) {
  return request.put<boolean, boolean>(
    `/admin/ai/provider/${encodeURIComponent(providerCode)}/status`,
    null,
    { params: { status } },
  )
}

export function deleteProvider(providerCode: string) {
  return request.delete<boolean, boolean>(
    `/admin/ai/provider/${encodeURIComponent(providerCode)}`,
  )
}

export function listAllEnabledProviders() {
  return request.get<AiProviderVO[], AiProviderVO[]>('/admin/ai/provider/all-enabled')
}

// ────────── Model 接口 ──────────

export function pageModels(keyword: string, pageNum: number, pageSize: number) {
  return request.get<PageResp<AiModelVO>, PageResp<AiModelVO>>('/admin/ai/model/page', {
    params: { keyword, pageNum, pageSize },
  })
}

export function getModel(modelCode: string) {
  return request.get<AiModelVO, AiModelVO>(`/admin/ai/model/${encodeURIComponent(modelCode)}`)
}

export function createModel(data: AiModelFormReq) {
  return request.post<number, number>('/admin/ai/model', data)
}

export function updateModel(modelCode: string, data: AiModelFormReq) {
  return request.put<boolean, boolean>(
    `/admin/ai/model/${encodeURIComponent(modelCode)}`,
    data,
  )
}

export function updateModelStatus(modelCode: string, status: number) {
  return request.put<boolean, boolean>(
    `/admin/ai/model/${encodeURIComponent(modelCode)}/status`,
    null,
    { params: { status } },
  )
}

export function deleteModel(modelCode: string) {
  return request.delete<boolean, boolean>(
    `/admin/ai/model/${encodeURIComponent(modelCode)}`,
  )
}

export function testModel(modelId: number) {
  return request.post<ConnectivityTestResultVO, ConnectivityTestResultVO>(
    `/admin/ai/model/${modelId}/test`,
  )
}

export function reloadAiConfig() {
  return request.post<string, string>('/admin/ai/model/reload')
}