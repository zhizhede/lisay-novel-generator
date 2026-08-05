package com.zzdzz.ai.llm.model;

/**
 * LLM 流式调用的"句柄 / 取消器"。
 *
 * <p>由 {@link com.zzdzz.ai.llm.client.LlmClient#streamChat} 返回，
 * 调用方在需要中止（用户点"取消" / SSE 客户端断开 / 超时）时调用 {@link #cancel()}。
 *
 * <p>实现语义：
 * <ul>
 *   <li>{@link #cancel()} 异步触发，调用后立即返回</li>
 *   <li>cancel 后不应再收到 onDelta 回调（实现需尽力而为）</li>
 *   <li>通常 cancel 之后还会触发一次 onComplete 或 onError 回调，但调用方应当忽略</li>
 * </ul>
 *
 * @author novel-generator
 * @since P4 D-14（2026-08-05）
 */
public interface LlmStreamCancellable {

    /**
     * 取消正在进行的流式调用。
     * 幂等：多次调用安全。
     */
    void cancel();

    /**
     * 是否已经被取消。
     */
    boolean isCancelled();
}