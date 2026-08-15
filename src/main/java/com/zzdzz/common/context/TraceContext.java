package com.zzdzz.common.context;

import com.zzdzz.ai.common.AiConstants;
import org.slf4j.MDC;

/**
 * traceId 上下文工具类（统一收口 SLF4J MDC 操作）。
 *
 * <p>核心职责：
 * <ul>
 *   <li>提供 {@link #MDC_KEY_TRACE_ID} 常量作为 MDC key，避免硬编码字符串散落</li>
 *   <li>封装 {@code getCurrentTraceId()} / {@code setCurrentTraceId(String)} / {@code clear()} 三个操作</li>
 *   <li>MDC key 值与 {@code com.zzdzz.ai.common.AiConstants.MDC_KEY_TRACE_ID} 保持一致，
 *       兼容 SkillEngine 现有实现（P3-now 2026-08-15 决策）</li>
 * </ul>
 *
 * <p>使用场景：
 * <ul>
 *   <li><b>入口</b>：TraceFilter（OncePerRequestFilter）调用 {@code setCurrentTraceId(...)}</li>
 *   <li><b>业务中</b>：Service / Aspect 调用 {@code getCurrentTraceId()} 获取当前请求的 traceId</li>
 *   <li><b>出口</b>：TraceFilter 在 finally 调用 {@code clear()}，避免 ThreadLocal 泄漏</li>
 * </ul>
 *
 * <p>注意：MDC 是 ThreadLocal，本工具类所有方法都是线程安全的，但调用方需保证
 * "set / 业务 / clear" 在同一线程内完成。
 *
 * @author zzdzz
 * @since 2026-08-15
 */
public final class TraceContext {

    /**
     * MDC 中 traceId 的 key（与 AiConstants.MDC_KEY_TRACE_ID 同值）。
     *
     * <p>注意：本常量值固定为 {@code "traceId"}（camelCase），是 SLF4J MDC 的 key，
     * 不是 JSON 字段名。logback pattern 模板里用 {@code %X{traceId:-}} 引用。
     */
    public static final String MDC_KEY_TRACE_ID = AiConstants.MDC_KEY_TRACE_ID;

    private TraceContext() {
        throw new AssertionError("No com.zzdzz.common.context.TraceContext instances for you!");
    }

    /**
     * 获取当前线程的 traceId。
     *
     * @return 当前 traceId；若 MDC 未设置，返回 {@code null}（注意：不是空字符串）
     */
    public static String getCurrentTraceId() {
        return MDC.get(MDC_KEY_TRACE_ID);
    }

    /**
     * 设置当前线程的 traceId。
     *
     * <p>注意：MDC 是 ThreadLocal，调用方需负责在请求结束时调用 {@link #clear()}。
     *
     * @param traceId traceId 字符串；{@code null} 会被 SLF4J MDC.put 忽略（保留旧值）
     */
    public static void setCurrentTraceId(String traceId) {
        if (traceId != null) {
            MDC.put(MDC_KEY_TRACE_ID, traceId);
        }
    }

    /**
     * 清理当前线程的 traceId。
     *
     * <p>仅清理 {@link #MDC_KEY_TRACE_ID} 这一个 key，不影响 MDC 中其他 key。
     */
    public static void clear() {
        MDC.remove(MDC_KEY_TRACE_ID);
    }
}
