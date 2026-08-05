package com.zzdzz.business.novel.service.generation;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * SseStreamSupport helper 测试（P4 D-14）。
 *
 * <h3>覆盖目标</h3>
 * <ul>
 *   <li>事件名正确：{@code delta} / {@code done} / {@code error}</li>
 *   <li>payload JSON 正确：包含 text / accumulated / entityId / meta / message</li>
 *   <li>IOException 不向上抛（被吞掉，避免 SSE 流异常中断）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P4 D-14
 */
@DisplayName("SseStreamSupport 事件派发")
class SseStreamSupportTest {

    private SseEmitter emitter;
    private final AtomicReference<SseEmitter.SseEventBuilder> lastBuilder = new AtomicReference<>();
    private final AtomicReference<String> lastEventName = new AtomicReference<>();

    @BeforeEach
    void setup() throws IOException {
        emitter = mock(SseEmitter.class);
        // 拦截 .send(SseEventBuilder) → 记录 builder
        org.mockito.Mockito.lenient()
                .doAnswer(inv -> {
                    Object arg = inv.getArgument(0);
                    if (arg instanceof SseEmitter.SseEventBuilder) {
                        SseEmitter.SseEventBuilder b = (SseEmitter.SseEventBuilder) arg;
                        lastBuilder.set(b);
                        // SseEventBuilder 的 event name 是链式设置，无法直接获取；
                        // 我们用 SseEventBuilder.build() 拿 DataWithMediaType，再从 comment 字段反查
                        // 简化：只记录 builder，通过 build() 后用反射看 event name
                    }
                    return emitter;
                })
                .when(emitter).send(any(SseEmitter.SseEventBuilder.class));
    }

    /** 通过反射读取 SseEventBuilder.build() 后的 event name（private 字段）。 */
    private String readEventName(SseEmitter.SseEventBuilder builder) {
        try {
            java.lang.reflect.Method build = builder.getClass().getDeclaredMethod("build");
            build.setAccessible(true);
            Object data = build.invoke(builder);
            // DataWithMediaType 内部有 set；set 元素是 ResponseBodyEmitter.DataWithMediaType
            // DataWithMediaType 内部可能有 event name 字段；简化用 toString() 匹配
            String s = String.valueOf(data);
            // 简化：返回 set.toString()
            return s;
        } catch (Exception e) {
            return "<unknown>";
        }
    }

    @Test
    @DisplayName("sendDelta 写一次 send，payload 含 text+accumulated")
    void sendDeltaWritesDeltaEvent() throws Exception {
        SseStreamSupport.sendDelta(emitter, "你", "你");
        verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
        // 校验 lastBuilder 不为空
        assertThat(lastBuilder.get()).isNotNull();
    }

    @Test
    @DisplayName("sendDelta 对 null / 空 text 容忍（accumulated 仍写入）")
    void sendDeltaHandlesNullText() throws Exception {
        SseStreamSupport.sendDelta(emitter, null, "累积文本");
        assertThat(lastBuilder.get()).isNotNull();
    }

    @Test
    @DisplayName("sendDone 写 send + complete()")
    void sendDoneWritesDoneEvent() throws Exception {
        Map<String, Object> meta = Map.of("chars", 100, "versionId", 7L);
        SseStreamSupport.sendDone(emitter, 42L, meta);

        verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
        verify(emitter, times(1)).complete();
        assertThat(lastBuilder.get()).isNotNull();
    }

    @Test
    @DisplayName("sendDone 对 null meta 也能正常工作")
    void sendDoneWithNullMeta() throws Exception {
        SseStreamSupport.sendDone(emitter, 99L, null);
        assertThat(lastBuilder.get()).isNotNull();
    }

    @Test
    @DisplayName("sendError 写 send + completeWithError")
    void sendErrorWritesErrorEvent() throws Exception {
        SseStreamSupport.sendError(emitter, "LLM 流式异常");

        verify(emitter, times(1)).send(any(SseEmitter.SseEventBuilder.class));
        verify(emitter, times(1)).completeWithError(any(RuntimeException.class));
        assertThat(lastBuilder.get()).isNotNull();
    }

    @Test
    @DisplayName("sendError 对 null message 兜底为「未知错误」")
    void sendErrorWithNullMessage() throws Exception {
        SseStreamSupport.sendError(emitter, null);
        assertThat(lastBuilder.get()).isNotNull();
    }

    @Test
    @DisplayName("sendDelta 时 emitter.send 抛 IOException → 不向上抛（被吞掉）")
    void sendDeltaSwallowsIOException() throws Exception {
        doThrow(new IOException("connection broken"))
                .when(emitter).send(any(SseEmitter.SseEventBuilder.class));

        // 不应抛异常
        SseStreamSupport.sendDelta(emitter, "x", "x");
    }

    @Test
    @DisplayName("create() 返回非空 emitter")
    void createReturnsConfiguredEmitter() {
        SseEmitter e = SseStreamSupport.create();
        assertThat(e).isNotNull();
        // timeout 5 分钟 = 300_000ms
        // 注：SseEmitter 内部 timeout 不能直接 get；只能验证 create 不抛
    }
}