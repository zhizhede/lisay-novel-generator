package com.zzdzz.ai.llm.model;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

import java.util.List;

/**
 * LLM Chat 响应。
 */
@Value
@Builder(toBuilder = true)
public class LlmChatResult {

    /** 实际使用的模型（上游可能与请求不同，如 fallback） */
    String model;

    /** 主输出内容 */
    String content;

    /** 工具调用列表（仅 Function Calling 场景） */
    List<ToolCall> toolCalls;

    /** 提示 token 数 */
    int promptTokens;

    /** 生成 token 数 */
    int completionTokens;

    /** 完成原因：stop / length / tool_calls / content_filter */
    String finishReason;

    /** 上游响应 ID */
    String responseId;

    /** 总 token 数（便捷方法） */
    public int totalTokens() {
        return promptTokens + completionTokens;
    }
}
