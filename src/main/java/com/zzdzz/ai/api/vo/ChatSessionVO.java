package com.zzdzz.ai.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * ChatSession 详情 VO。
 */
@Value
@Builder(toBuilder = true)
public class ChatSessionVO {
    Long id;
    String title;
    String summary;
    String modelCode;
    Integer messageCount;
    OffsetDateTime lastMessageAt;
    Short status;
    OffsetDateTime createTime;
}