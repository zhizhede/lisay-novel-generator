package com.zzdzz.business.novel.service.parser.internal.candidate;

/**
 * 单条规则的命中证据。
 *
 * <p>三条用途：
 * <ul>
 *   <li>prompt 拼装：让 LLM 看到规则证据做"确认/修正"</li>
 *   <li>审核 UI：展示每条候选"为什么被认作章节"</li>
 *   <li>回溯调试：规则结果与最终入库 diff</li>
 * </ul>
 *
 * @author novel-generator
 * @since 2026-08-09 (Layer 1)
 */
public record RuleHit(
        CandidateRule rule,
        int hitLine,
        String snippet,
        String note
) {
    /** 紧凑格式化（用于 prompt 拼装与日志） */
    public String render() {
        return String.format("[%s line=%d] %s — %s",
                rule.name(), hitLine,
                snippet == null ? "" : snippet.trim(),
                note == null ? "" : note);
    }
}
