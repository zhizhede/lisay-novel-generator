package com.zzdzz.ai.llm.model;

import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;

import java.util.List;
import java.util.Map;

/**
 * LLM Chat 调用入参（OpenAI 协议）。
 */
@Value
@Builder(toBuilder = true)
public class LlmChatRequest {

    /** 模型编码（来自 ModelRouter） */
    @NonNull String model;

    /** 消息列表 */
    @NonNull
    @Singular("message")
    List<Message> messages;

    /** 温度（0~2）；null 表示使用上游默认 */
    Double temperature;

    /** top_p 核采样；null 表示使用上游默认 */
    Double topP;

    /** 最大生成 token 数；null 表示不限 */
    Integer maxTokens;

    /** 是否流式响应（P1 暂不实现流式） */
    boolean stream;

    /** 调用方标识（用于上游风控/限流） */
    String user;

    /** 透传额外字段（tools / response_format 等 P2+ 用） */
    Map<String, Object> extra;
}
