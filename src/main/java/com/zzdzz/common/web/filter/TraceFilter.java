package com.zzdzz.common.web.filter;

import com.zzdzz.common.context.TraceContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * traceId 注入 Filter（在 HTTP 请求入口统一设置 MDC）。
 *
 * <p>职责：
 * <ol>
 *   <li>从请求 header {@code X-Trace-Id} 读取入站 traceId（支持 upstream 网关透传）</li>
 *   <li>若入站无 traceId，则后端生成 32 位 hex UUID</li>
 *   <li>将 traceId 写入 MDC（TraceContext.setCurrentTraceId），供下游 Service / Aspect / Logger 使用</li>
 *   <li>在 finally 中清理 MDC，避免 ThreadLocal 泄漏污染下一个请求</li>
 * </ol>
 *
 * <p>设计要点：
 * <ul>
 *   <li>使用 {@link OncePerRequestFilter} 保证同一请求链只执行一次（防止 forward/include 重复触发）</li>
 *   <li>{@link Ordered#HIGHEST_PRECEDENCE} 保证早于 AuthInterceptor（HandlerInterceptor）和业务 Controller 执行</li>
 *   <li>traceId 响应透传依赖 {@code Result.success/error} 内部从 MDC 拿值（P3-now #3 改造），
 *       不在此 Filter 显式写 response header（避免双写不一致）</li>
 * </ul>
 *
 * <p>注意：本 Filter 仅对 Web 请求生效；非 HTTP 调用（如单元测试直接 invoke Service）的
 * traceId 由调用方自行 setCurrentTraceId。
 *
 * @author zzdzz
 * @since 2026-08-15
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceFilter extends OncePerRequestFilter {

    /**
     * 入站 / 出站 traceId header 名（沿用业界惯例 X-Request-Id 变体）。
     */
    public static final String HEADER_TRACE_ID = "X-Trace-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String traceId = resolveTraceId(request);
        TraceContext.setCurrentTraceId(traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            // 清理 MDC，避免线程复用时把上一个请求的 traceId 带到下一个请求
            TraceContext.clear();
        }
    }

    /**
     * 解析 traceId：优先读入站 header，无则生成。
     *
     * <p>入站 header 来源：
     * <ul>
     *   <li>前端 axios 请求拦截器透传（前端 #7 改造后）</li>
     *   <li>upstream 网关 / Istio / Envoy 注入（预留兼容）</li>
     *   <li>手工 curl 测试时手动指定</li>
     * </ul>
     *
     * @param request HTTP 请求
     * @return 32 位 hex traceId，永不为 null
     */
    private String resolveTraceId(HttpServletRequest request) {
        String incoming = request.getHeader(HEADER_TRACE_ID);
        if (incoming != null && !incoming.isBlank()) {
            // 入站 header 优先（透传场景），但裁剪到 32 字符防恶意长字符串
            return sanitize(incoming);
        }
        // 后端生成 32 位 hex（UUID 去横线）
        return UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * 清洗 traceId：去空白 + 截断到 32 字符 + 只保留合法字符。
     *
     * <p>防护：
     * <ul>
     *   <li>恶意长字符串（DoS 防护）</li>
     *   <li>特殊字符（SQL 注入 / 日志注入防护）</li>
     * </ul>
     */
    private String sanitize(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.length() > 32) {
            trimmed = trimmed.substring(0, 32);
        }
        // 只保留 [a-zA-Z0-9-_]，过滤掉其他字符
        return trimmed.replaceAll("[^a-zA-Z0-9_-]", "");
    }
}
