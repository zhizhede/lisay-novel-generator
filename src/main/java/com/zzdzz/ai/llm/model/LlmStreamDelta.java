package com.zzdzz.ai.llm.model;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

/**
 * LLM 流式增量回调数据模型（token-by-token）。
 *
 * <p>由 {@link com.zzdzz.ai.llm.client.LlmClient#streamChat} 在收到上游 SSE chunk 时回调。
 *
 * @author novel-generator
 * @since P4 D-14（2026-08-05）
 */
@Value
@Builder(toBuilder = true)
public class LlmStreamDelta {

    /** 增量文本（已经剥离 SSE 协议，纯字符串）。 */
    @NonNull String text;

    /** 累计已生成的完整内容（便于部分 UI 直接渲染，不需要再外部维护 StringBuilder）。 */
    String accumulated;

    /** 完成原因（仅在 type=COMPLETE 时有值）：stop / length / tool_calls / content_filter。 */
    String finishReason;

    /** 流事件类型。 */
    @NonNull Type type;

    /** 提示 token 数（仅 COMPLETE 时可靠）。 */
    int promptTokens;

    /** 已生成 token 数（仅 COMPLETE 时可靠）。 */
    int completionTokens;

    /** 上游响应 ID（COMPLETE 时填充）。 */
    String responseId;

    public enum Type {
        /** 增量文本（中间）。 */
        DELTA,
        /** 流式结束（最后一条，由客户端 LLM 完成最后一条 token 后触发）。 */
        COMPLETE,
        /** 错误（流被中断或上游返回错误事件）。 */
        ERROR
    }
}