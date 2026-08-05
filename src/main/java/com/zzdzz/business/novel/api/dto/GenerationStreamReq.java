package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

import java.util.Map;

/**
 * 通用生成流式请求 DTO（P4 D-14 / D-16）。
 *
 * <p>4 个生成类型（章节 / 细纲 / 大纲 / 素材）共用此 DTO 触发 SSE 流式生成。
 *
 * <p><b>P4 D-16 断点续传</b>：通过 {@link #accumulated} + {@link #resumeToken} 实现：
 * <ul>
 *   <li>{@code accumulated} 客户端保存的"已生成内容"（含 LLM 中断时未完成的部分）</li>
 *   <li>{@code resumeToken} 服务端校验 token（防止乱续传）</li>
 * </ul>
 * 服务端检测到 accumulated 非空时，自动在 prompt 里追加"请从以下位置继续"指令，
 * 并把 accumulated 拼接到所有 delta 事件的 accumulated 字段中。
 *
 * @author novel-generator
 * @since P4 D-14（2026-08-05）/ D-16（2026-08-06）
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class GenerationStreamReq {

    /** 生成类型：chapter | chapter-outline | outline | material。 */
    String kind;

    /** 业务目标 ID（章节 ID / 细纲 ID / 项目 ID / ...）。 */
    Long targetId;

    /** 选用的 Skill code（必填，决定系统提示词）。 */
    String skillCode;

    /** 用户输入（主题 / 上下文 / 关键词）。 */
    String userInput;

    /** 模板骨架 code（v1-full / v1-simple / v1-lite ...），可空。 */
    String skeletonCode;

    /** 透传扩展参数（如 materialCategory / temperature / maxTokens）。 */
    Map<String, Object> extra;

    // ─────────────────────────────────────────────────────────────
    // P4 D-16: 断点续传字段
    // ─────────────────────────────────────────────────────────────

    /**
     * 续传时客户端保存的"已生成内容"。非空时启用 prompt continuation 模式。
     *
     * <p>服务端行为：
     * <ul>
     *   <li>自动在 SkillRequest.userInput 末尾追加续写指令</li>
     *   <li>所有 SSE delta 事件的 accumulated 字段 = priorAccumulated + llmAccumulated</li>
     *   <li>落库时最终 content = priorAccumulated + llmFinalContent</li>
     * </ul>
     */
    String accumulated;

    /**
     * 续传校验 token（防止越权 / 误用）。
     *
     * <p>格式建议：{@code sha256(targetId ":" skillCode ":" accumulated.length ":" "novel-generator-v1")}
     * 客户端生成时调一次 hash，服务端校验失败时拒绝 resume。
     *
     * <p>非 resume 场景可空。
     */
    String resumeToken;
}