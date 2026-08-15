package com.zzdzz.common.web.filter;

import com.zzdzz.common.context.TraceContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TraceFilter 单元测试（基于 Spring Mock API，不启 Spring 容器）。
 *
 * <p>覆盖场景：
 * <ul>
 *   <li>入站 header 带 X-Trace-Id → MDC 沿用</li>
 *   <li>入站 header 无 X-Trace-Id → 后端生成 32 位 hex</li>
 *   <li>finally 块清理 MDC（线程复用安全）</li>
 *   <li>恶意入站 traceId（超长 / 特殊字符）被 sanitize</li>
 *   <li>chain.doFilter 抛异常时 MDC 仍清理</li>
 * </ul>
 */
@DisplayName("TraceFilter 单元测试")
class TraceFilterTest {

    private TraceFilter filter;

    @BeforeEach
    void setUp() {
        filter = new TraceFilter();
        MDC.clear();
    }

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Nested
    @DisplayName("MDC 注入")
    class MdcInjection {

        @Test
        @DisplayName("入站 header 带 X-Trace-Id → 沿用该值")
        void shouldUseIncomingTraceId() throws ServletException, IOException {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            req.addHeader(TraceFilter.HEADER_TRACE_ID, "abc123def456");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            AtomicReference<String> mdcDuringChain = new AtomicReference<>();
            FilterChain chain = (request, response) ->
                    mdcDuringChain.set(TraceContext.getCurrentTraceId());

            filter.doFilter(req, resp, chain);

            assertThat(mdcDuringChain.get()).isEqualTo("abc123def456");
        }

        @Test
        @DisplayName("入站 header 无 X-Trace-Id → 后端生成 32 位 hex")
        void shouldGenerateTraceIdWhenHeaderMissing() throws ServletException, IOException {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            AtomicReference<String> mdcDuringChain = new AtomicReference<>();
            FilterChain chain = (request, response) ->
                    mdcDuringChain.set(TraceContext.getCurrentTraceId());

            filter.doFilter(req, resp, chain);

            String generated = mdcDuringChain.get();
            assertThat(generated)
                    .isNotNull()
                    .hasSize(32)
                    .matches("[0-9a-f]{32}");
        }

        @Test
        @DisplayName("入站 header 是空字符串 → 走 fallback 生成")
        void shouldFallbackWhenHeaderBlank() throws ServletException, IOException {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            req.addHeader(TraceFilter.HEADER_TRACE_ID, "");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            AtomicReference<String> mdcDuringChain = new AtomicReference<>();
            FilterChain chain = (request, response) ->
                    mdcDuringChain.set(TraceContext.getCurrentTraceId());

            filter.doFilter(req, resp, chain);

            assertThat(mdcDuringChain.get())
                    .hasSize(32)
                    .matches("[0-9a-f]{32}");
        }
    }

    @Nested
    @DisplayName("MDC 清理（finally）")
    class MdcCleanup {

        @Test
        @DisplayName("chain 正常返回后 MDC 已清理（防线程复用污染）")
        void shouldClearMdcAfterChain() throws ServletException, IOException {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            req.addHeader(TraceFilter.HEADER_TRACE_ID, "test-id");
            MockHttpServletResponse resp = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            filter.doFilter(req, resp, chain);

            assertThat(TraceContext.getCurrentTraceId()).isNull();
            assertThat(MDC.get(TraceContext.MDC_KEY_TRACE_ID)).isNull();
        }

        @Test
        @DisplayName("chain 抛异常时 MDC 仍清理（try/finally 保证）")
        void shouldClearMdcEvenWhenChainThrows() {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            req.addHeader(TraceFilter.HEADER_TRACE_ID, "test-id-throw");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            FilterChain throwingChain = (request, response) -> {
                throw new ServletException("intentional failure");
            };

            try {
                filter.doFilter(req, resp, throwingChain);
            } catch (Exception expected) {
                // expected
            }

            // 即便抛异常，MDC 也必须清理（finally 兜底）
            assertThat(TraceContext.getCurrentTraceId()).isNull();
        }

        @Test
        @DisplayName("不影响 MDC 中其他 key（只清 traceId）")
        void shouldOnlyClearTraceIdNotOtherKeys() throws ServletException, IOException {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            FilterChain chain = (request, response) -> {
                // 业务代码顺便 set 其他 MDC key（模拟实际场景）
                MDC.put("userId", "42");
                // 验证 traceId 已注入
                assertThat(TraceContext.getCurrentTraceId()).isNotNull();
            };

            filter.doFilter(req, resp, chain);

            // filter finally 清理后，userId 应该还在（filter 不该清别人的 key）
            assertThat(MDC.get("userId")).isEqualTo("42");
            assertThat(TraceContext.getCurrentTraceId()).isNull();
        }
    }

    @Nested
    @DisplayName("sanitize 入站 traceId")
    class Sanitize {

        @Test
        @DisplayName("超长字符串被截断到 32 字符")
        void shouldTruncateLongTraceId() throws ServletException, IOException {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            String longId = "a".repeat(100);
            req.addHeader(TraceFilter.HEADER_TRACE_ID, longId);
            MockHttpServletResponse resp = new MockHttpServletResponse();

            AtomicReference<String> mdcDuringChain = new AtomicReference<>();
            FilterChain chain = (request, response) ->
                    mdcDuringChain.set(TraceContext.getCurrentTraceId());

            filter.doFilter(req, resp, chain);

            assertThat(mdcDuringChain.get()).hasSize(32);
        }

        @Test
        @DisplayName("特殊字符被过滤（只保留 [a-zA-Z0-9_-]）")
        void shouldFilterSpecialChars() throws ServletException, IOException {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            req.addHeader(TraceFilter.HEADER_TRACE_ID, "abc<script>alert(1)</script>");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            AtomicReference<String> mdcDuringChain = new AtomicReference<>();
            FilterChain chain = (request, response) ->
                    mdcDuringChain.set(TraceContext.getCurrentTraceId());

            filter.doFilter(req, resp, chain);

            // 过滤后只剩 abc（其他都被 [^a-zA-Z0-9_-] 替换为空）
            String result = mdcDuringChain.get();
            assertThat(result)
                    .doesNotContain("<")
                    .doesNotContain(">")
                    .doesNotContain("(")
                    .doesNotContain(")")
                    .matches("[a-zA-Z0-9_-]+");
        }

        @Test
        @DisplayName("trim 后空字符串被 fallback 生成")
        void shouldFallbackWhenOnlyWhitespace() throws ServletException, IOException {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            req.addHeader(TraceFilter.HEADER_TRACE_ID, "   ");
            MockHttpServletResponse resp = new MockHttpServletResponse();

            AtomicReference<String> mdcDuringChain = new AtomicReference<>();
            FilterChain chain = (request, response) ->
                    mdcDuringChain.set(TraceContext.getCurrentTraceId());

            filter.doFilter(req, resp, chain);

            String result = mdcDuringChain.get();
            // trim 后空，sanitize 变空串 → fallback 生成
            assertThat(result).isNotEqualTo("   ").hasSize(32);
        }
    }

    @Nested
    @DisplayName("OncePerRequestFilter 行为")
    class OncePerRequest {

        @Test
        @DisplayName("正常请求通过（verify 不会抛异常）")
        void shouldPassNormalRequest() throws ServletException, IOException {
            MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/test");
            MockHttpServletResponse resp = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();

            // 不应该抛异常
            filter.doFilter(req, resp, chain);
            // chain 被调用过
            assertThat(chain.getRequest()).isNotNull();
        }
    }
}
