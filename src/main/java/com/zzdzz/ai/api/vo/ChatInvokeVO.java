package com.zzdzz.ai.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * Client 端 - AI 对话测试出参（P3-now 2026-07-29）。
 */
@Value
@Builder(toBuilder = true)
public class ChatInvokeVO {

    /** AI 生成的文本内容。 */
    String content;

    /** 实际使用的模型编码（前端展示用）。 */
    String usedModel;

    /** 提示 token 数（估算）。 */
    Integer promptTokens;

    /** 生成 token 数（上游返回）。 */
    Integer completionTokens;

    /** 总 token 数。 */
    Integer totalTokens;

    /** 调用耗时（毫秒）。 */
    Long latencyMs;

    /** 上游响应 ID（OpenAI request id）。 */
    String responseId;

    /** 完成原因：stop / length / content_filter。 */
    String finishReason;
}