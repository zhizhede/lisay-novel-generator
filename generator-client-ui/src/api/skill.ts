import request from './request'

/**
 * 客户端 Skill 库 API（只读）
 *
 * <p>CRUD 由 admin 端 {@code /api/admin/ai/skill} 提供；客户端仅查询。
 * 复用 {@link com.zzdzz.ai.client.controller.ClientSkillController}。
 */

/** 列出所有 Skill code + name（列表页用） */
export const listClientSkillCodes = () => request.get('/client/ai/skill/codes')

/** TemplateGenerateDialog 兼容别名（保持外部 import 命名一致） */
export const listSkillCodes = listClientSkillCodes

/** 查看单个 Skill 完整详情（含 systemPrompt 正文） */
export const getClientSkillDetail = (code: string) => request.get(`/client/ai/skill/${code}`)