package com.zzdzz.business.novel.service.parser.internal;

import com.zzdzz.business.novel.persistence.entity.NovelParseLogDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseLogMapper;
import com.zzdzz.business.novel.service.generation.SseStreamSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 解析 SSE 断线重放服务（M2.6）。
 *
 * <h2>使用场景</h2>
 * <p>前端 SSE 连接断开（如网络抖动 / 浏览器刷新），重连时传 {@code lastSequenceNo}；
 * 服务端从 {@code novel_parse_log} 查 {@code sequence_no > lastSequenceNo} 的所有事件，
 * 按 sequenceNo 顺序补发给前端。</p>
 *
 * <h2>为什么需要重放</h2>
 * <p>SSE 是单向长连接，断线期间服务端产生的事件会丢失；
 * 重放是 SSE 应用的标准补救手段（GitHub / Slack 都用类似机制）。</p>
 *
 * <h2>性能</h2>
 * <p>{@code novel_parse_log} 已有索引 {@code uk_novel_parse_log_job_seq}（partial unique），
 * 重放查询是 O(log N)；重放后 sequenceNo 计数器已 in-memory 持续递增，不会重复推。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ParseSseReplayService {

    private final NovelParseLogMapper logMapper;
    private final ParseSseRegistry sseRegistry;

    /**
     * 断线重放：把 lastSequenceNo 之后的事件按序号补发给 emitter。
     *
     * @param emitter        新的 SSE emitter（已注册到 sseRegistry）
     * @param jobId          解析任务 id
     * @param lastSequenceNo 客户端最后接收的 sequenceNo（0 表示全量重放）
     * @return 重放事件数
     */
    public int replayTo(SseEmitter emitter, long jobId, long lastSequenceNo) {
        List<NovelParseLogDO> missed = logMapper.selectForReplay(jobId, lastSequenceNo);
        if (missed.isEmpty()) {
            log.debug("[SSE/Replay] jobId={} lastSeq={} 无事件需重放", jobId, lastSequenceNo);
            return 0;
        }
        log.info("[SSE/Replay] jobId={} lastSeq={} 重放 {} 个事件",
                jobId, lastSequenceNo, missed.size());

        for (NovelParseLogDO logEntry : missed) {
            // 反序列化 payload + 推送
            String payloadJson = logEntry.getPayload() == null ? "{}" : logEntry.getPayload();
            String eventName = logEntry.getEventType() == null ? "unknown" : logEntry.getEventType().toLowerCase();
            // 用 sendEvent 推：payload 是 String JSON 而不是 Map
            try {
                emitter.send(SseEmitter.event()
                        .name(eventName)
                        .id(String.valueOf(logEntry.getSequenceNo()))
                        .data(payloadJson, org.springframework.http.MediaType.APPLICATION_JSON));
            } catch (Exception e) {
                log.warn("[SSE/Replay] 重放事件 seq={} 失败：{}", logEntry.getSequenceNo(), e.toString());
            }
        }
        return missed.size();
    }
}