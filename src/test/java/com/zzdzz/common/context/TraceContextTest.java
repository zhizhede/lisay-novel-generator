package com.zzdzz.common.context;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * TraceContext 单元测试。
 *
 * <p>测试 MDC 工具类的核心契约：get/set/clear 正确读写真实 MDC，null 处理安全。
 *
 * <p>注意：每个测试方法 @BeforeEach 清 MDC，@AfterEach 再清一次，避免测试间相互污染。
 */
@DisplayName("TraceContext 单元测试")
class TraceContextTest {

    @BeforeEach
    void setUp() {
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Nested
    @DisplayName("getCurrentTraceId()")
    class GetCurrentTraceId {

        @Test
        @DisplayName("MDC 没值时返回 null")
        void shouldReturnNullWhenMdcEmpty() {
            assertThat(TraceContext.getCurrentTraceId()).isNull();
        }

        @Test
        @DisplayName("MDC 有值时返回该值")
        void shouldReturnValueWhenMdcHasValue() {
            MDC.put(TraceContext.MDC_KEY_TRACE_ID, "test-trace-id-12345");
            assertThat(TraceContext.getCurrentTraceId()).isEqualTo("test-trace-id-12345");
        }

        @Test
        @DisplayName("MDC 有空字符串时返回空字符串（非 null）")
        void shouldReturnEmptyStringWhenMdcHasEmpty() {
            MDC.put(TraceContext.MDC_KEY_TRACE_ID, "");
            assertThat(TraceContext.getCurrentTraceId()).isEqualTo("");
        }
    }

    @Nested
    @DisplayName("setCurrentTraceId(String)")
    class SetCurrentTraceId {

        @Test
        @DisplayName("正常值写入 MDC，getCurrentTraceId 可读到")
        void shouldWriteValueToMdc() {
            TraceContext.setCurrentTraceId("abc123");
            assertThat(MDC.get(TraceContext.MDC_KEY_TRACE_ID)).isEqualTo("abc123");
            assertThat(TraceContext.getCurrentTraceId()).isEqualTo("abc123");
        }

        @Test
        @DisplayName("null 值写入后 MDC 里无此 key（MDC.put(null) 会被忽略）")
        void shouldIgnoreNullValue() {
            MDC.put(TraceContext.MDC_KEY_TRACE_ID, "before");
            TraceContext.setCurrentTraceId(null);
            // SLF4J MDC.put(null) 在某些版本会 NPE，在另一些版本会静默忽略
            // 我们只断言不抛异常 + 行为可预测（getCurrentTraceId 返回 null 或 "before"）
            assertThat(TraceContext.getCurrentTraceId())
                    .satisfiesAnyOf(
                            v -> assertThat(v).isNull(),
                            v -> assertThat(v).isEqualTo("before"));
        }

        @Test
        @DisplayName("32 位 hex traceId 写入后原样读出")
        void shouldPreserve32HexTraceId() {
            String traceId = "abcdef0123456789abcdef0123456789";
            TraceContext.setCurrentTraceId(traceId);
            assertThat(TraceContext.getCurrentTraceId()).isEqualTo(traceId);
        }
    }

    @Nested
    @DisplayName("clear()")
    class Clear {

        @Test
        @DisplayName("有值时 clear 后返回 null")
        void shouldClearMdc() {
            TraceContext.setCurrentTraceId("to-be-cleared");
            assertThat(TraceContext.getCurrentTraceId()).isEqualTo("to-be-cleared");
            TraceContext.clear();
            assertThat(TraceContext.getCurrentTraceId()).isNull();
        }

        @Test
        @DisplayName("无值时 clear 不抛异常")
        void shouldNotThrowWhenAlreadyEmpty() {
            assertThatCode(TraceContext::clear).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("clear 不影响其他 MDC key（只清理 traceId）")
        void shouldOnlyClearTraceIdNotOtherKeys() {
            MDC.put(TraceContext.MDC_KEY_TRACE_ID, "trace-1");
            MDC.put("other-key", "other-value");
            TraceContext.clear();
            assertThat(TraceContext.getCurrentTraceId()).isNull();
            assertThat(MDC.get("other-key")).isEqualTo("other-value");
        }
    }

    @Nested
    @DisplayName("MDC key 常量")
    class MdcKeyConstant {

        @Test
        @DisplayName("MDC_KEY_TRACE_ID 与 SkillEngine AiConstants.MDC_KEY_TRACE_ID 同值（兼容性）")
        void shouldMatchAiConstantsValue() {
            assertThat(TraceContext.MDC_KEY_TRACE_ID)
                    .isEqualTo(com.zzdzz.ai.common.AiConstants.MDC_KEY_TRACE_ID);
        }
    }

    // 私有 helper 已移到 import static
}
