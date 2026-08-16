package com.zzdzz.business.novel.service.parser.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.zzdzz.business.novel.persistence.entity.NovelParseLogDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseLogMapper;
import com.zzdzz.business.novel.service.parser.internal.ParseEventSequenceManager;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.ParseSseRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * 默认事件发布器单元测试。
 *
 * <p>验证每个 publish 方法都同时：写 DB + 推 SSE。</p>
 */
@DisplayName("DefaultParseEventPublisher 事件发布")
class DefaultParseEventPublisherTest {

    private NovelParseLogMapper logMapper;
    private ParseEventSequenceManager sequenceManager;
    private ParseSseRegistry sseRegistry;
    private DefaultParseEventPublisher publisher;

    @BeforeEach
    void setUp() {
        logMapper = mock(NovelParseLogMapper.class);
        sequenceManager = mock(ParseEventSequenceManager.class);
        sseRegistry = mock(ParseSseRegistry.class);
        // 2026-08-16: 注入 Primary ObjectMapper（带 ToStringSerializer for Long）替代裸 new ObjectMapper()。
        // 测试环境用裸 ObjectMapper，断言只验证写入动作不验证 payload 序列化内容。
        com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();

        publisher = new DefaultParseEventPublisher(mapper, logMapper, sequenceManager, sseRegistry);

        // mock 序号管理器返回递增序号
        when(sequenceManager.nextSequenceNo(anyLong())).thenReturn(1L, 2L, 3L, 4L, 5L, 6L, 7L);
        // mock sseRegistry 返回空集（默认无订阅者）
        when(sseRegistry.getEmitters(anyLong())).thenReturn(Set.of());
    }

    @Test
    @DisplayName("publishStageStart：写 DB + 推 SSE（含 total + message）")
    void publishStageStart() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        when(sseRegistry.getEmitters(100L)).thenReturn(Set.of(emitter));

        publisher.publishStageStart(100L, ParseStage.CHAPTER_SPLIT, 10, "切章开始");

        // 验证 DB 写入
        ArgumentCaptor<NovelParseLogDO> captor = ArgumentCaptor.forClass(NovelParseLogDO.class);
        verify(logMapper).insert(captor.capture());
        NovelParseLogDO log = captor.getValue();
        assertEquals(100L, log.getJobId());
        assertEquals("STAGE_START", log.getEventType());
        assertEquals(1L, log.getSequenceNo());

        // 验证 SSE 推送
        verify(emitter, atLeastOnce()).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    @DisplayName("publishStageProgress：写 DB + 推 SSE")
    void publishStageProgress() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        when(sseRegistry.getEmitters(100L)).thenReturn(Set.of(emitter));

        publisher.publishStageProgress(100L, ParseStage.CHAPTER_OUTLINE, 5, 10, "进度 5/10");

        verify(logMapper).insert(any(NovelParseLogDO.class));
        verify(emitter, atLeastOnce()).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    @DisplayName("publishChapterDone：写 DB + 推 SSE")
    void publishChapterDone() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        when(sseRegistry.getEmitters(100L)).thenReturn(Set.of(emitter));

        publisher.publishChapterDone(100L, ParseStage.CHAPTER_OUTLINE, 1L, 1, "SUCCESS");

        ArgumentCaptor<NovelParseLogDO> captor = ArgumentCaptor.forClass(NovelParseLogDO.class);
        verify(logMapper).insert(captor.capture());
        assertEquals("CHAPTER_DONE", captor.getValue().getEventType());
        assertEquals(1L, captor.getValue().getChapterId());
        verify(emitter, atLeastOnce()).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    @DisplayName("publishReviewWait：写 DB + 推 SSE（含 deadline）")
    void publishReviewWait() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        when(sseRegistry.getEmitters(100L)).thenReturn(Set.of(emitter));

        OffsetDateTime deadline = OffsetDateTime.now().plusSeconds(30);
        publisher.publishReviewWait(100L, deadline, null);

        ArgumentCaptor<NovelParseLogDO> captor = ArgumentCaptor.forClass(NovelParseLogDO.class);
        verify(logMapper).insert(captor.capture());
        assertEquals("REVIEW_WAIT", captor.getValue().getEventType());
        assertNotNull(captor.getValue().getPayload());
        verify(emitter, atLeastOnce()).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    @DisplayName("publishError：写 DB + 推 SSE")
    void publishError() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        when(sseRegistry.getEmitters(100L)).thenReturn(Set.of(emitter));

        publisher.publishError(100L, ParseStage.CHAPTER_OUTLINE,
                "NOVEL_PARSE_OUTLINE_FAILED", "LLM timeout");

        ArgumentCaptor<NovelParseLogDO> captor = ArgumentCaptor.forClass(NovelParseLogDO.class);
        verify(logMapper).insert(captor.capture());
        assertEquals("ERROR", captor.getValue().getEventType());
        assertTrue(captor.getValue().getPayload().contains("NOVEL_PARSE_OUTLINE_FAILED"));
    }

    @Test
    @DisplayName("publishDone：写 DB + 推 SSE + 关闭 emitter + 清 sequenceNo 计数器")
    void publishDone() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        when(sseRegistry.getEmitters(100L)).thenReturn(Set.of(emitter));

        publisher.publishDone(100L, null);

        verify(logMapper).insert(any(NovelParseLogDO.class));
        verify(emitter, atLeastOnce()).send(any(SseEmitter.SseEventBuilder.class));
        verify(emitter).complete();    // DONE 后关闭
        verify(sequenceManager).clear(100L);  // 清理计数器
    }

    @Test
    @DisplayName("无 emitter 订阅时：只写 DB，不抛异常")
    void noSubscribers() {
        when(sseRegistry.getEmitters(100L)).thenReturn(Set.of());

        // 不抛异常
        publisher.publishStageStart(100L, ParseStage.CHAPTER_SPLIT, 10, "切章开始");

        // DB 仍写入
        verify(logMapper).insert(any(NovelParseLogDO.class));
    }

    @Test
    @DisplayName("DB 写失败 → 不影响 SSE 推送")
    void dbFailureContinueSse() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        when(sseRegistry.getEmitters(100L)).thenReturn(Set.of(emitter));
        when(logMapper.insert(any(NovelParseLogDO.class))).thenThrow(new RuntimeException("DB connection lost"));

        // 不抛异常（DB 失败被吞）
        publisher.publishStageStart(100L, ParseStage.CHAPTER_SPLIT, 10, "切章开始");

        // SSE 仍推送
        verify(emitter, atLeastOnce()).send(any(SseEmitter.SseEventBuilder.class));
    }

    @Test
    @DisplayName("sequenceNo 单调递增：每个调用 nextSequenceNo 拿一次")
    void sequenceNoIncrement() throws IOException {
        SseEmitter emitter = mock(SseEmitter.class);
        when(sseRegistry.getEmitters(100L)).thenReturn(Set.of(emitter));

        publisher.publishStageStart(100L, ParseStage.CHAPTER_SPLIT, 0, "msg1");
        publisher.publishStageProgress(100L, ParseStage.CHAPTER_SPLIT, 1, 10, "msg2");
        publisher.publishChapterDone(100L, ParseStage.CHAPTER_SPLIT, 1L, 1, "SUCCESS");

        // sequenceNo 应被调 3 次
        verify(sequenceManager, times(3)).nextSequenceNo(100L);
    }
}