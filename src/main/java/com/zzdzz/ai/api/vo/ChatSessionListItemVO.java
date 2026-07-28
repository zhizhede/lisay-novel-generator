package com.zzdzz.ai.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * ChatSession 列表项 VO（侧边栏用）。
 */
@Value
@Builder(toBuilder = true)
public class ChatSessionListItemVO {
    Long id;
    String title;
    String modelCode;
    Integer messageCount;
    OffsetDateTime lastMessageAt;
}