package com.zzdzz.business.novel.service.parser.internal;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.OffsetDateTime;

/**
 * 小说解析 - 解析事件 record。
 *
 * <p>SSE 推送 + DB 持久化的统一事件结构。
 * 序列化：{@link #payload} 为 {@link JsonNode}（Jackson），序列化为 JSONB 存 DB + JSON 推 SSE。</p>
 *
 * @param jobId      关联解析任务 id
 * @param eventType  事件类型
 * @param stage      事件发生阶段（用于过滤）
 * @param chapterId  关联章节 id（章节级事件；阶段级事件可 null）
 * @param sequenceNo 事件序号（单调递增，断线重放）
 * @param payload    事件数据 JSON（自由结构）
 * @param occurredAt 事件实际发生时间
 */
public record ParseEvent(
        Long jobId,
        ParseEventType eventType,
        ParseStage stage,
        Long chapterId,
        Long sequenceNo,
        JsonNode payload,
        OffsetDateTime occurredAt
) {
}