package com.zzdzz.business.novel.service.parser.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.business.novel.persistence.entity.NovelParseLogDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseLogMapper;
import com.zzdzz.business.novel.service.generation.SseStreamSupport;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseEventSequenceManager;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.ParseSseRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 默认事件发布器（DB + SSE 双写，M2.6）。
 *
 * <h2>两路输出</h2>
 * <ol>
 *   <li><b>DB 持久化</b>：写 {@code novel_parse_log}（事件溯源 + 断线重放）</li>
 *   <li><b>SSE 实时推送</b>：通过 {@link SseStreamSupport#sendEvent} 推送给所有订阅的 emitter</li>
 * </ol>
 *
 * <h2>sequenceNo 保证</h2>
 * <p>每个 jobId 内 sequenceNo 通过 {@link ParseEventSequenceManager} 单调递增。
 * 即使有多个 emitter 同时订阅，序号也是单调递增的（顺序由发布顺序决定）。</p>
 *
 * <h2>失败容忍</h2>
 * <p>DB 写失败 → 仍推 SSE（前端能继续），但日志记录失败
 * （运维可手动修复 DB 数据）。SSE 推失败 → DB 已记录（断线重放兜底）。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnMissingBean(name = "customParseEventPublisher")
public class DefaultParseEventPublisher implements ParseEventPublisher {

    // 2026-08-16: 不再用 new ObjectMapper()（裸 new 不带 Long→String 规则，写 DB 时
    // chapterId 等 Long 字段会被序列化为数字形式，ParseSseReplayService 重放时前端
    // Number() 解析会丢精度）。改为注入 Spring 的 Primary ObjectMapper（带 ToStringSerializer
    // for Long），保证 payload 写 DB 就是 String 形式 chapterId。
    private final ObjectMapper mapper;
    private final NovelParseLogMapper logMapper;
    private final ParseEventSequenceManager sequenceManager;
    private final ParseSseRegistry sseRegistry;

    @Override
    public void publishStageStart(long jobId, ParseStage stage, int total, String message) {
        publishEvent(jobId, ParseEventTypeAdapter.STAGE_START, stage, null,
                Map.of("total", total, "message", message == null ? "" : message));
    }

    @Override
    public void publishStageProgress(long jobId, ParseStage stage, int current, int total, String message) {
        publishEvent(jobId, ParseEventTypeAdapter.STAGE_PROGRESS, stage, null,
                Map.of("current", current, "total", total,
                        "message", message == null ? "" : message));
    }

    @Override
    public void publishChapterDone(long jobId, ParseStage stage, long chapterId, int chapterIndex, String status) {
        publishEvent(jobId, ParseEventTypeAdapter.CHAPTER_DONE, stage, chapterId,
                Map.of("chapterIndex", chapterIndex, "status", status == null ? "" : status));
    }

    @Override
    public void publishReviewWait(long jobId, OffsetDateTime deadline, JsonNode chaptersPayload) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("deadline", deadline == null ? "" : deadline.toString());
        payload.put("chapters", chaptersPayload == null ? Map.of() : chaptersPayload);
        publishEvent(jobId, ParseEventTypeAdapter.REVIEW_WAIT, ParseStage.REVIEW_WAITING, null, payload);
    }

    @Override
    public void publishReviewAction(long jobId, String action, JsonNode payload) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("action", action == null ? "" : action);
        p.put("payload", payload == null ? Map.of() : payload);
        publishEvent(jobId, ParseEventTypeAdapter.REVIEW_ACTION, ParseStage.REVIEW_WAITING, null, p);
    }

    @Override
    public void publishError(long jobId, ParseStage stage, String errorCode, String errorMessage) {
        publishEvent(jobId, ParseEventTypeAdapter.ERROR, stage, null,
                Map.of("errorCode", errorCode == null ? "" : errorCode,
                        "errorMessage", errorMessage == null ? "" : errorMessage));
    }

    @Override
    public void publishDone(long jobId, JsonNode statsPayload) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("stats", statsPayload == null ? Map.of() : statsPayload);
        publishEvent(jobId, ParseEventTypeAdapter.DONE, ParseStage.COMPLETED, null, p);
        // 全部完成后清除 sequenceNo 计数器（释放内存）
        sequenceManager.clear(jobId);
    }

    @Override
    public void publishChapterRetry(long jobId, long chapterId, Integer chapterIndex, String status, String message) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("chapterId", chapterId);
        p.put("chapterIndex", chapterIndex == null ? -1 : chapterIndex);
        p.put("status", status == null ? "" : status);
        p.put("message", message == null ? "" : message);
        publishEvent(jobId, ParseEventTypeAdapter.CHAPTER_RETRY, ParseStage.CHAPTER_OUTLINE, chapterId, p);
    }

    /**
     * 核心发布方法：写 DB + 推 SSE。
     */
    private void publishEvent(long jobId, ParseEventTypeAdapter type, ParseStage stage,
                              Long chapterId, Map<String, Object> payload) {
        long sequenceNo = sequenceManager.nextSequenceNo(jobId);
        OffsetDateTime now = OffsetDateTime.now();

        // ① 写 novel_parse_log
        try {
            NovelParseLogDO logEntry = new NovelParseLogDO();
            logEntry.setJobId(jobId);
            logEntry.setEventType(type.name());
            logEntry.setChapterId(chapterId);
            logEntry.setSequenceNo(sequenceNo);
            logEntry.setOccurredAt(now);
            logEntry.setPayload(serializePayload(payload));
            logMapper.insert(logEntry);
        } catch (Exception e) {
            log.error("[ParseEvent/DB] jobId={} event={} seq={} DB 写失败",
                    jobId, type, sequenceNo, e);
            // 不抛异常，继续推 SSE（前端可继续接收）
        }

        // ② SSE 推送给所有订阅 emitter
        Set<SseEmitter> emitters = sseRegistry.getEmitters(jobId);
        if (emitters.isEmpty()) {
            log.debug("[ParseEvent/SSE] jobId={} event={} seq={} 无订阅者",
                    jobId, type, sequenceNo);
            return;
        }
        for (SseEmitter emitter : emitters) {
            SseStreamSupport.sendEvent(emitter, type.eventName(), payload, sequenceNo);
        }

        // ③ DONE 事件 → 关闭 SSE 连接
        if (type == ParseEventTypeAdapter.DONE) {
            for (SseEmitter emitter : emitters) {
                SseStreamSupport.sendComplete(emitter);
            }
        }
    }

    /**
     * 序列化 payload 为 JSON 字符串（DB 存 JSONB）。
     */
    private String serializePayload(Map<String, Object> payload) {
        if (payload == null) return "{}";
        try {
            return mapper.writeValueAsString(payload);
        } catch (Exception e) {
            log.warn("[ParseEvent] payload 序列化失败", e);
            return "{}";
        }
    }

    /**
     * 内部事件类型适配器（避免与公共 enum 重复定义）。
     */
    private enum ParseEventTypeAdapter {
        STAGE_START,
        STAGE_PROGRESS,
        CHAPTER_DONE,
        CHAPTER_RETRY,
        REVIEW_WAIT,
        REVIEW_ACTION,
        ERROR,
        DONE;

        public String eventName() {
            return name().toLowerCase();
        }
    }
}