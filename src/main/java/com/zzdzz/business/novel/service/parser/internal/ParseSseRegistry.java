package com.zzdzz.business.novel.service.parser.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 解析 SSE emitter 注册表（M2.6）。
 *
 * <h2>职责</h2>
 * <p>维护 {@code jobId → SseEmitter} 映射，供事件推送时定位目标 emitter。</p>
 * <ul>
 *   <li>{@link #register(long, SseEmitter)} - Controller 在建立 SSE 连接时注册</li>
 *   <li>{@link #unregister(long, SseEmitter)} - 连接断开时反注册</li>
 *   <li>{@link #getEmitters(long)} - 事件推送时拿所有 emitter 广播</li>
 * </ul>
 *
 * <h2>支持多连接</h2>
 * <p>一个 jobId 可对应多个 emitter（同一任务多个前端标签页订阅）。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Component
public class ParseSseRegistry {

    /** jobId → Set&lt;SseEmitter&gt;（多连接支持） */
    private final ConcurrentHashMap<Long, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

    /**
     * 注册 emitter。
     */
    public void register(long jobId, SseEmitter emitter) {
        emitters.computeIfAbsent(jobId, k -> ConcurrentHashMap.newKeySet()).add(emitter);
        emitter.onCompletion(() -> unregister(jobId, emitter));
        emitter.onTimeout(() -> unregister(jobId, emitter));
        emitter.onError(ex -> unregister(jobId, emitter));
        log.debug("[SSE/Registry] jobId={} 注册 emitter，当前连接数={}",
                jobId, emitters.get(jobId).size());
    }

    /**
     * 反注册 emitter。
     */
    public void unregister(long jobId, SseEmitter emitter) {
        Set<SseEmitter> set = emitters.get(jobId);
        if (set != null) {
            set.remove(emitter);
            if (set.isEmpty()) {
                emitters.remove(jobId);
            }
        }
    }

    /**
     * 获取 jobId 对应的所有 emitter（不可修改视图）。
     */
    public Set<SseEmitter> getEmitters(long jobId) {
        Set<SseEmitter> set = emitters.get(jobId);
        if (set == null || set.isEmpty()) {
            return Set.of();
        }
        return Set.copyOf(set);
    }

    /**
     * 当前注册的 jobId 数（监控用）。
     */
    public int activeJobCount() {
        return emitters.size();
    }
}