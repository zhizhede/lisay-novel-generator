package com.zzdzz.ai.internal.util;

import org.springframework.stereotype.Component;

/**
 * API Key 脱敏工具（接口对外 + 日志输出共用）。
 *
 * <p>P2-now 规则（2026-07-26）：
 * <ul>
 *   <li>DB 仍存明文（P2-now 妥协方案，P2.5 加密）</li>
 *   <li>对外 VO 永远走 {@link #mask(String)}，避免任何路径回显明文</li>
 *   <li>mask 规则：保留前 4 + 后 4，中间替换为 {@code ***}；长度不足 8 全掩</li>
 * </ul>
 *
 * <p>P2.5 落地 AES-GCM 加密后，本类继续用于"解密后展示"，规则不变。
 *
 * @see com.zzdzz.ai.api.vo.AiProviderVO
 * @see com.zzdzz.ai.api.vo.AiModelVO
 */
@Component
public class ApiKeyMasker {

    /** 通用 mask 格式：{@code 前4 + *** + 后4} */
    private static final String PLACEHOLDER = "***";

    /**
     * 对 {@code rawKey} 做脱敏，返回给前端的展示值。
     *
     * @param rawKey 明文（可能为 null）
     * @return mask 后的字符串；null/空/太短全部走全掩
     */
    public String mask(String rawKey) {
        if (rawKey == null || rawKey.isEmpty()) {
            return "";
        }
        int len = rawKey.length();
        if (len < 8) {
            return PLACEHOLDER;
        }
        return rawKey.substring(0, 4) + PLACEHOLDER + rawKey.substring(len - 4);
    }

    /**
     * 是否是已 mask 的字符串（前端回传"想修改但不重新填写"时识别）。
     *
     * <p>约定：mask 后字符串必含 {@code ***}。前端要"留空=不改"语义时，传空字符串即可，
     * 这里只用于双向校验（防止把 mask 值误当明文入库）。
     */
    public boolean isMasked(String value) {
        return value != null && value.contains(PLACEHOLDER);
    }
}