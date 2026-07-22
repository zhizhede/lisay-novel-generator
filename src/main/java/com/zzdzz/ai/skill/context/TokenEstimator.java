package com.zzdzz.ai.skill.context;

import com.zzdzz.ai.common.AiConstants;

/**
 * Token 数估算器（P1 阶段粗略估算，P3 接入 tiktoken）。
 *
 * <p>经验公式：中文 1 字 ≈ 1.6 token；英文 1 词 ≈ 1.3 token。
 *
 * <p>DEEP：为什么不做精确计算？
 * 答：P1 阶段没有 tokenizer 依赖，避免引入 jtokkit / tiktoken。
 *     精确 token 控制在 P3 / RAG 阶段做。
 */
public final class TokenEstimator {

    private TokenEstimator() {}

    /** 估算字符串的 token 数。 */
    public static int estimate(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        int chinese = 0;
        int ascii = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FA5) {
                chinese++;
            } else if (c >= 0x0020 && c <= 0x007E) {
                ascii++;
            }
        }
        int others = text.length() - chinese - ascii;
        return (int) Math.ceil(chinese * 1.6 + ascii * 0.3 + others * 0.5);
    }

    /** 估算是否超限。 */
    public static boolean exceeds(String text, int maxTokens) {
        return estimate(text) > maxTokens;
    }

    public static int maxAllowed() {
        return AiConstants.DEFAULT_CONTEXT_MAX_TOKENS;
    }
}
