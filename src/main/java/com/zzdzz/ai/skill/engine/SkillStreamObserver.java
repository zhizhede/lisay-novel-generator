package com.zzdzz.ai.skill.engine;

/**
 * Skill 流式回调观察者（由 {@link SkillEngine#invokeStreamed} 回调）。
 *
 * <p>事件序列保证：
 * <ul>
 *   <li>{@link #onDelta} 可能调用 0..N 次</li>
 *   <li>{@link #onComplete} 或 {@link #onError} 恰好调用一次（终止事件）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P4 D-14（2026-08-05）
 */
public interface SkillStreamObserver {

    /**
     * 每个 token 增量回调（已剥离 SSE 协议，纯文本增量）。
     *
     * @param text        本次增量文本（可能 1-10 字符）
     * @param accumulated 截至目前 LLM 累计输出的完整内容
     */
    void onDelta(String text, String accumulated);

    /**
     * 流式完成回调（最终事件之一）。
     *
     * @param finalContent     LLM 完整响应内容
     * @param promptTokens     提示 token 数（可能为 0，如果上游未回 usage）
     * @param completionTokens 生成 token 数（可能为 0）
     */
    void onComplete(String finalContent, int promptTokens, int completionTokens);

    /**
     * 流式错误回调（终止事件之一，与 onComplete 互斥）。
     */
    void onError(String message);
}