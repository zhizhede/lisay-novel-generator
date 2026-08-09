package com.zzdzz.business.novel.service.parser.internal.candidate;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * Layer 1 候选章节边界（规则预筛产物）。
 *
 * <h2>字段语义</h2>
 * <ul>
 *   <li>{@code chapterIndex} — 预编号 1..N（重排前）</li>
 *   <li>{@code title} — 候选标题（推断或原文照抄）</li>
 *   <li>{@code startOffset} — 候选起始字符偏移（从 0 开始）</li>
 *   <li>{@code endOffset} — 候选结束字符偏移（开区间；通常 = 下一候选 startOffset 或 fullText.length()）</li>
 *   <li>{@code confidence} — 置信度 0..100（规则基线 + 加减分；被 EXCLUDE 触发时强制归零）</li>
 *   <li>{@code evidence} — 证据链（多条规则命中可叠加）</li>
 * </ul>
 *
 * <p><b>NOT</b> 用于持久化（候选是瞬时对象）；终态数据由
 * {@link com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO} 承载。
 * 若 Phase 3 加 evidenceJson 列持久化，此 record 可被 jackson 序列化。</p>
 *
 * @author novel-generator
 * @since 2026-08-09 (Layer 1)
 */
@Value
@Builder(toBuilder = true)
public class ChapterBoundaryCandidate {

    /** 预编号：1..N（重排前） */
    int chapterIndex;

    /** 候选标题（推断或原文照抄） */
    String title;

    /** 候选起始偏移（字符数，从 0 开始） */
    int startOffset;

    /** 候选结束偏移（开区间；通常 = 下一候选 startOffset 或 fullText.length()） */
    int endOffset;

    /** 置信度 0..100 */
    int confidence;

    /** 证据链（多条规则命中可叠加） */
    List<RuleHit> evidence;

    /** 不可变：仅替换 endOffset（用于阶段 G"重排 + 计算 endOffset"） */
    public ChapterBoundaryCandidate withEndOffset(int newEnd) {
        return this.toBuilder().endOffset(newEnd).build();
    }

    /** 不可变：仅替换 chapterIndex（用于阶段 G"按 startOffset 排序后重新编号"） */
    public ChapterBoundaryCandidate withChapterIndex(int newIdx) {
        return this.toBuilder().chapterIndex(newIdx).build();
    }

    /** 不可变：仅替换 confidence（用于阶段 E"冲突熔断"） */
    public ChapterBoundaryCandidate withConfidence(int newConf) {
        return this.toBuilder().confidence(newConf).build();
    }
}
