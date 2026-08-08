package com.zzdzz.business.novel.service.parser.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * 解析 SSE 注册表单元测试。
 */
@DisplayName("ParseSseRegistry emitter 注册")
class ParseSseRegistryTest {

    private ParseSseRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new ParseSseRegistry();
    }

    @Test
    @DisplayName("register：注册后 getEmitters 返回该 emitter")
    void registerAndGet() {
        SseEmitter emitter = mock(SseEmitter.class);
        registry.register(100L, emitter);

        Set<SseEmitter> set = registry.getEmitters(100L);
        assertEquals(1, set.size());
        assertTrue(set.contains(emitter));
        assertEquals(1, registry.activeJobCount());
    }

    @Test
    @DisplayName("register：同一 jobId 可注册多个 emitter")
    void registerMultiple() {
        SseEmitter e1 = mock(SseEmitter.class);
        SseEmitter e2 = mock(SseEmitter.class);
        registry.register(100L, e1);
        registry.register(100L, e2);

        Set<SseEmitter> set = registry.getEmitters(100L);
        assertEquals(2, set.size());
        assertTrue(set.contains(e1));
        assertTrue(set.contains(e2));
    }

    @Test
    @DisplayName("unregister：移除指定 emitter")
    void unregister() {
        SseEmitter e1 = mock(SseEmitter.class);
        SseEmitter e2 = mock(SseEmitter.class);
        registry.register(100L, e1);
        registry.register(100L, e2);

        registry.unregister(100L, e1);

        Set<SseEmitter> set = registry.getEmitters(100L);
        assertEquals(1, set.size());
        assertTrue(set.contains(e2));
        assertFalse(set.contains(e1));
    }

    @Test
    @DisplayName("unregister：最后一个 emitter 移除后，jobId 清理")
    void unregisterRemovesJob() {
        SseEmitter emitter = mock(SseEmitter.class);
        registry.register(100L, emitter);
        assertEquals(1, registry.activeJobCount());

        registry.unregister(100L, emitter);
        assertEquals(0, registry.activeJobCount());
        assertTrue(registry.getEmitters(100L).isEmpty());
    }

    @Test
    @DisplayName("unregister：未注册的 jobId → 无副作用")
    void unregisterUnknownJob() {
        SseEmitter emitter = mock(SseEmitter.class);
        registry.unregister(999L, emitter);
        // 不抛异常
        assertEquals(0, registry.activeJobCount());
    }

    @Test
    @DisplayName("getEmitters：未注册 jobId → 空 Set")
    void getEmittersEmpty() {
        Set<SseEmitter> set = registry.getEmitters(999L);
        assertNotNull(set);
        assertTrue(set.isEmpty());
    }

    @Test
    @DisplayName("getEmitters：返回的 Set 不可修改")
    void getEmittersImmutable() {
        SseEmitter emitter = mock(SseEmitter.class);
        registry.register(100L, emitter);

        Set<SseEmitter> set = registry.getEmitters(100L);
        assertThrows(UnsupportedOperationException.class,
                () -> set.add(mock(SseEmitter.class)),
                "getEmitters 返回的 Set 应不可修改");
    }
}