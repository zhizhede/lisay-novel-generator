package com.zzdzz.ai.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * ChatMessage 详情 VO（消息流用）。
 */
@Value
@Builder(toBuilder = true)
public class ChatMessageVO {
    Long id;
    Long sessionId;
    String role;
    String content;
    String toolName;
    String toolCalls;
    String usedModel;
    Integer totalTokens;
    Integer latencyMs;
    String finishReason;
    String errorMessage;
    OffsetDateTime createTime;
}