package com.zzdzz.business.novel.service.parser.internal.candidate;

import com.zzdzz.business.novel.service.parser.internal.ChapterRegex;

/**
 * Layer 1 候选生成规则枚举。
 *
 * <h2>设计原则</h2>
 * <ol>
 *   <li>复用现有 12 种 {@link ChapterRegex} 作为 IDENTIFIER 主体
 *       （避免 Layer 1 重写正则基础设施）</li>
 *   <li>仅新增 Layer 1 独有的 5 种：SHORT_STORY_TITLE / IN_TOC_SECTION /
 *       INTERNAL_SUB_SECTION / SHORT_BODY_AFTER_TITLE / LIKELY_PAGE_NUMBER</li>
 *   <li>{@code baseScore} 暴露为字段，便于未来"权重走 llm_params JSON"灵活调优
 *       （详见设计稿 §11 推荐）</li>
 * </ol>
 *
 * <h2>冲突熔断建议</h2>
 * <p>当 EXCLUDE 类规则与 IDENTIFIER 类规则同时命中同一行，
 * Generator 主类会强制把该候选的 confidence 设为 0 并标注 conflictReason。
 * 见 {@link ChapterBoundaryCandidateGenerator} 注释 §阶段E。</p>
 *
 * @author novel-generator
 * @since 2026-08-09 (Layer 1)
 */
public enum CandidateRule {

    // ============ IDENTIFIER 类（复用现有 ChapterRegex） ============

    /** 【第N章】 */
    CN_BRACKET_NUMBERED(RuleKind.IDENTIFIER, ChapterRegex.CN_BRACKET_NUMBERED, 95),

    /** 第N卷 第N章 */
    CN_VOLUME_CHAPTER(RuleKind.IDENTIFIER, ChapterRegex.CN_VOLUME_CHAPTER, 90),

    /** 第N章 */
    CN_NUMBERED(RuleKind.IDENTIFIER, ChapterRegex.CN_NUMBERED, 88),

    /** 第N回 */
    CN_NUMBERED_HUI(RuleKind.IDENTIFIER, ChapterRegex.CN_NUMBERED_HUI, 88),

    /** 第N节 */
    CN_NUMBERED_JIE(RuleKind.IDENTIFIER, ChapterRegex.CN_NUMBERED_JIE, 88),

    /** 第001章（前导零） */
    CN_NUMBERED_PADDED(RuleKind.IDENTIFIER, ChapterRegex.CN_NUMBERED_PADDED, 90),

    /** CHAPTER N: title */
    EN_CHAPTER_TITLE(RuleKind.IDENTIFIER, ChapterRegex.EN_CHAPTER_TITLE, 92),

    /** Chapter N / CHAPTER N */
    EN_CHAPTER(RuleKind.IDENTIFIER, ChapterRegex.EN_CHAPTER, 88),

    /** Part N / Section N */
    EN_PART(RuleKind.IDENTIFIER, ChapterRegex.EN_PART, 85),

    /** N、标题（短篇集） */
    CN_SHORT_TITLE(RuleKind.IDENTIFIER, ChapterRegex.CN_SHORT_TITLE, 90),

    /** 序章 / 楔子 / 引子 / 前言 / 序言 / 序 */
    CN_SPECIAL(RuleKind.IDENTIFIER, ChapterRegex.CN_SPECIAL, 80),

    /** 终章 / 尾声 / 后记 / 番外 / 结语 / 完结 / 终 */
    CN_ENDING(RuleKind.IDENTIFIER, ChapterRegex.CN_ENDING, 80),

    // ============ IDENTIFIER 类（Layer 1 新增） ============

    /**
     * 独行中文短篇标题，如 "大衮"、"塞勒菲斯" 等。
     * 命中条件：上下空行 + 后接 ≥500 字符正文 + 不在 TOC 段。
     */
    SHORT_STORY_TITLE(RuleKind.IDENTIFIER, null, 75),

    // ============ EXCLUDE 类（命中即过滤候选） ============

    /** 行在目录段（前 10% 文本 + 附近有"目录/CONTENTS/目次/INDEX/TOC"独立标题） */
    IN_TOC_SECTION(RuleKind.EXCLUDE, null, 0),

    /** 章内小节号（1500 字符内已用作 start 的同中文数字 → 防"疯狂山脉"等长篇内部小节） */
    INTERNAL_SUB_SECTION(RuleKind.EXCLUDE, null, 0),

    /** 候选后正文过短（<200 字符），置信度归零 */
    SHORT_BODY_AFTER_TITLE(RuleKind.EXCLUDE, null, 0),

    /** 孤立页码样式（独行数字 + 上下文短 + 不符合任何章节形态） */
    LIKELY_PAGE_NUMBER(RuleKind.EXCLUDE, null, 0);

    private final RuleKind kind;
    private final ChapterRegex linkedRegex;
    private final int baseScore;

    CandidateRule(RuleKind kind, ChapterRegex linkedRegex, int baseScore) {
        this.kind = kind;
        this.linkedRegex = linkedRegex;
        this.baseScore = baseScore;
    }

    public RuleKind kind() { return kind; }
    public ChapterRegex linkedRegex() { return linkedRegex; }
    public int baseScore() { return baseScore; }

    /** 该规则是否有匹配能力（IDENTIFIER 且 linkedRegex 非空） */
    public boolean hasLinkedRegex() { return linkedRegex != null; }
}
