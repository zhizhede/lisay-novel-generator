package com.zzdzz.ai.llm.model;

import lombok.Builder;
import lombok.NonNull;
import lombok.Value;

/**
 * 单条消息（OpenAI Chat 协议）。
 *
 * <p>不可变，可作为 HashMap key，跨层传递安全。
 */
@Value
@Builder(toBuilder = true)
public class Message {

    @NonNull MessageRole role;

    /** 文本内容；assistant 角色可能为 null（仅返回 tool_calls） */
    String content;

    /** 工具调用 ID（仅 role=TOOL 时有意义） */
    String toolCallId;

    /** 工具调用列表（仅 role=ASSISTANT 且上游要求 Function Calling 时有值） */
    java.util.List<ToolCall> toolCalls;

    public static Message system(String content) {
        return Message.builder().role(MessageRole.SYSTEM).content(content).build();
    }

    public static Message user(String content) {
        return Message.builder().role(MessageRole.USER).content(content).build();
    }

    public static Message assistant(String content) {
        return Message.builder().role(MessageRole.ASSISTANT).content(content).build();
    }
}
