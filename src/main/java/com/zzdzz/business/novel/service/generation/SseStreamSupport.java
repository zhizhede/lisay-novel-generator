package com.zzdzz.business.novel.service.generation;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * SSE 流式派发 helper（业务侧统一封装）。
 *
 * <p>P4 D-14 起，4 个生成 controller（章节 / 细纲 / 大纲 / 素材）共用此工具
 * 推送 delta / done / error 三类事件。
 *
 * <p>事件命名规范：
 * <ul>
 *   <li>{@code delta} —— 每个 token 增量（payload: { text, accumulated }）</li>
 *   <li>{@code done}  —— 流式完成（payload: { entityId, meta }）</li>
 *   <li>{@code error} —— 流式错误（payload: { message }）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P4 D-14（2026-08-05）
 */
@Slf4j
public final class SseStreamSupport {

    private SseStreamSupport() {}

    /** 默认 SSE 超时：5 分钟（足够 4 万字章节生成）。 */
    public static final long DEFAULT_TIMEOUT_MILLIS = 5L * 60_000L;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * 创建 SseEmitter（默认超时）。
     */
    public static SseEmitter create() {
        return create(DEFAULT_TIMEOUT_MILLIS);
    }

    /**
     * 创建 SseEmitter（自定义超时）。
     */
    public static SseEmitter create(long timeoutMillis) {
        SseEmitter emitter = new SseEmitter(timeoutMillis);
        emitter.onTimeout(() -> {
            log.warn("[SSE] 超时触发");
            try { emitter.complete(); } catch (Exception ignored) {}
        });
        emitter.onError((ex) -> log.warn("[SSE] 错误触发: {}", ex.toString()));
        return emitter;
    }

    /** 推送 delta 事件（每次 LLM token 增量）。 */
    public static void sendDelta(SseEmitter emitter, String text, String accumulated) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("text", text == null ? "" : text);
            payload.put("accumulated", accumulated == null ? "" : accumulated);
            emitter.send(SseEmitter.event()
                    .name("delta")
                    .id(String.valueOf(System.nanoTime()))
                    .data(MAPPER.writeValueAsString(payload), org.springframework.http.MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException e) {
            log.warn("[SSE] sendDelta 失败: {}", e.toString());
            try { emitter.completeWithError(e); } catch (Exception ignored) {}
        }
    }

    /** 推送 done 事件（流式完成）。 */
    public static void sendDone(SseEmitter emitter, Long entityId, Map<String, Object> meta) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("entityId", entityId);
            payload.put("meta", meta == null ? Map.of() : meta);
            emitter.send(SseEmitter.event()
                    .name("done")
                    .id(String.valueOf(System.nanoTime()))
                    .data(MAPPER.writeValueAsString(payload), org.springframework.http.MediaType.APPLICATION_JSON));
            emitter.complete();
        } catch (IOException | IllegalStateException e) {
            log.warn("[SSE] sendDone 失败: {}", e.toString());
            try { emitter.completeWithError(e); } catch (Exception ignored) {}
        }
    }

    /** 推送 error 事件（流式错误）。 */
    public static void sendError(SseEmitter emitter, String message) {
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("message", message == null ? "未知错误" : message);
            emitter.send(SseEmitter.event()
                    .name("error")
                    .id(String.valueOf(System.nanoTime()))
                    .data(MAPPER.writeValueAsString(payload), org.springframework.http.MediaType.APPLICATION_JSON));
            emitter.completeWithError(new RuntimeException(message));
        } catch (Exception e) {
            log.warn("[SSE] sendError 失败: {}", e.toString());
            try { emitter.completeWithError(e); } catch (Exception ignored) {}
        }
    }
}