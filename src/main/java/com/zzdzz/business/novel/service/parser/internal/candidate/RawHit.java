package com.zzdzz.business.novel.service.parser.internal.candidate;

import com.zzdzz.business.novel.service.parser.internal.ChapterMatch;

/**
 * Registry 单行命中 → 候选转换的中间产物。
 *
 * <p>Registry 一行只能命中一种现有 ChapterRegex；多个 IDENTIFIER 命中同一行时，
 * 由于 ChapterRegex 已按 priority 排序，第一条命中优先，本记录不再保留竞争信息。</p>
 *
 * @author novel-generator
 * @since 2026-08-09 (Layer 1)
 */
public record RawHit(
        /** 经 Layer 1 映射后的候选规则枚举（CN_NUMERIC → CN_NUMBERED 等同义映射）*/
        CandidateRule mappedRule,

        /** Registry 返回的原始单行匹配（含原始 title / startPos / endPos） */
        ChapterMatch match,

        /** 该行在 fullText 中的起始字符偏移 */
        int startOffset,

        /** 该行在 lines 列表中的下标（0-based） */
        int hitLineIndex
) {
}
