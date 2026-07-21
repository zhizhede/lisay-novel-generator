import request from './request'

/** 小说生成请求参数 */
export interface GenerateNovelReq {
  /** 大纲 ID */
  outlineId?: string
  /** 章号 */
  chapterNo?: number
  /** 提示词（可选覆盖） */
  prompt?: string
}

/** 小说生成结果 */
export interface GenerateNovelResp {
  /** 章节 ID */
  chapterId: string
  /** 章节标题 */
  title: string
  /** 生成内容 */
  content: string
  /** Token 用量 */
  usage?: {
    promptTokens: number
    completionTokens: number
    totalTokens: number
  }
}

/** 触发小说生成（流式/非流式根据后端实现） */
export function generateNovel(data: GenerateNovelReq) {
  return request.post<GenerateNovelResp, GenerateNovelResp>('/novel/generate', data)
}

/** 获取生成历史 */
export function listNovelHistory(params: { page?: number; size?: number }) {
  return request.get('/novel/history', { params })
}

/** 健康检查：测试前后端连通性 */
export function healthCheck() {
  return request.get<string, string>('/health')
}