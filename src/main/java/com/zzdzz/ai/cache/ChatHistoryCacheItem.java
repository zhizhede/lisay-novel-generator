package com.zzdzz.ai.cache;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 对话短期记忆缓存条目（P3 Day 3 Redis 增强，2026-07-30）。
 *
 * <p>最小集：id / role / content。用于 ClientChatController 多轮上下文拼装。
 * 不缓存 metadata（tokens / latency / toolCalls 等）—— 那些属于审计字段，每次新调用重新计算。
 *
 * <p>用 {@code @Data} 让 GenericJackson2JsonRedisSerializer 反序列化时能恢复字段。
 *
 * @author novel-generator
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ChatHistoryCacheItem {
    private Long id;
    private String role;
    private String content;
}