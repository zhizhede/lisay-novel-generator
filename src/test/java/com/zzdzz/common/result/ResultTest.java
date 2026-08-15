package com.zzdzz.common.result;

import com.zzdzz.common.context.TraceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Result 单元测试：traceId 自动注入行为。
 *
 * <p>覆盖场景：
 * <ul>
 *   <li>MDC 有值时，success/error 各方法返回的 Result 自动带 traceId</li>
 *   <li>MDC 没值时，traceId 字段为 null（不抛异常）</li>
 *   <li>data 不影响 traceId 注入</li>
 *   <li>4 个静态方法行为一致</li>
 * </ul>
 */
@DisplayName("Result 单元测试（traceId 注入）")
class ResultTest {

    @BeforeEach
    void setUp() {
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Nested
    @DisplayName("Result.success()")
    class SuccessNoArg {

        @Test
        @DisplayName("MDC 有值时自动注入 traceId")
        void shouldInjectTraceIdFromMdc() {
            TraceContext.setCurrentTraceId("test-success-001");
            Result<String> r = Result.success();
            assertThat(r.getTraceId()).isEqualTo("test-success-001");
            assertThat(r.getCode()).isEqualTo(0);
            assertThat(r.getMessage()).isEqualTo("success");
            assertThat(r.getData()).isNull();
        }

        @Test
        @DisplayName("MDC 没值时 traceId 为 null")
        void shouldHaveNullTraceIdWhenMdcEmpty() {
            Result<String> r = Result.success();
            assertThat(r.getTraceId()).isNull();
            assertThat(r.getCode()).isEqualTo(0);
        }
    }

    @Nested
    @DisplayName("Result.success(T)")
    class SuccessWithData {

        @Test
        @DisplayName("data 非 null + MDC 有值 → 同时携带 data 和 traceId")
        void shouldCarryDataAndTraceId() {
            TraceContext.setCurrentTraceId("test-success-with-data");
            Result<String> r = Result.success("payload");
            assertThat(r.getData()).isEqualTo("payload");
            assertThat(r.getTraceId()).isEqualTo("test-success-with-data");
        }

        @Test
        @DisplayName("data 为 null + MDC 有值 → traceId 仍注入")
        void shouldInjectTraceIdEvenWhenDataNull() {
            TraceContext.setCurrentTraceId("test-null-data");
            Result<String> r = Result.success(null);
            assertThat(r.getData()).isNull();
            assertThat(r.getTraceId()).isEqualTo("test-null-data");
        }
    }

    @Nested
    @DisplayName("Result.error(int, String)")
    class ErrorWithCodeAndMessage {

        @Test
        @DisplayName("MDC 有值时 error 自动注入 traceId")
        void shouldInjectTraceIdOnError() {
            TraceContext.setCurrentTraceId("test-error-001");
            Result<String> r = Result.error(2110, "JSON 语法错误");
            assertThat(r.getCode()).isEqualTo(2110);
            assertThat(r.getMessage()).isEqualTo("JSON 语法错误");
            assertThat(r.getTraceId()).isEqualTo("test-error-001");
            assertThat(r.getData()).isNull();
        }

        @Test
        @DisplayName("MDC 没值时 error traceId 为 null")
        void shouldHaveNullTraceIdOnErrorWhenMdcEmpty() {
            Result<String> r = Result.error(2110, "JSON 语法错误");
            assertThat(r.getTraceId()).isNull();
            assertThat(r.getCode()).isEqualTo(2110);
        }
    }

    @Nested
    @DisplayName("Result.error(ResultCode)")
    class ErrorWithResultCode {

        @Test
        @DisplayName("MDC 有值时 ResultCode error 自动注入 traceId")
        void shouldInjectTraceIdOnResultCodeError() {
            TraceContext.setCurrentTraceId("test-error-rc");
            Result<String> r = Result.error(ResultCode.JSON_SYNTAX_ERROR);
            assertThat(r.getCode()).isEqualTo(2110);
            assertThat(r.getTraceId()).isEqualTo("test-error-rc");
        }

        @Test
        @DisplayName("MDC 没值时 ResultCode error traceId 为 null")
        void shouldHaveNullTraceIdOnResultCodeErrorWhenMdcEmpty() {
            Result<String> r = Result.error(ResultCode.JSON_SYNTAX_ERROR);
            assertThat(r.getTraceId()).isNull();
            assertThat(r.getCode()).isEqualTo(2110);
        }
    }

    @Nested
    @DisplayName("timestamp 兼容性")
    class TimestampBackwardCompat {

        @Test
        @DisplayName("success() 创建后 timestamp 自动设置")
        void shouldSetTimestampOnSuccess() {
            long before = System.currentTimeMillis();
            Result<String> r = Result.success();
            long after = System.currentTimeMillis();
            assertThat(r.getTimestamp()).isBetween(before, after);
        }

        @Test
        @DisplayName("error() 创建后 timestamp 自动设置")
        void shouldSetTimestampOnError() {
            long before = System.currentTimeMillis();
            Result<String> r = Result.error(2110, "x");
            long after = System.currentTimeMillis();
            assertThat(r.getTimestamp()).isBetween(before, after);
        }
    }
}
