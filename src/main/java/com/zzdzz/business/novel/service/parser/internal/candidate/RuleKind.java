package com.zzdzz.business.novel.service.parser.internal.candidate;

/**
 * 候选规则的语义分类。
 *
 * <h2>三种语义</h2>
 * <ul>
 *   <li>{@link #IDENTIFIER}    命中 → 产生一条候选</li>
 *   <li>{@link #EXCLUDE}       命中 → 把已产生候选从结果中移除</li>
 *   <li>{@link #CONTEXT_BOOST} 命中 → 不产生/移除候选，只调整置信度</li>
 * </ul>
 *
 * <p>冲突熔断规则（详见 Generator 注释）：
 * 当 EXCLUDE 与 IDENTIFIER 同时命中同一行，EXCLUDE 胜出，候选被移除。
 * 当 EXCLUDE 与 CONTEXT_BOOST 同时命中同一行，EXCLUDE 胜出。
 *
 * @author novel-generator
 * @since 2026-08-09 (Layer 1)
 */
public enum RuleKind {
    IDENTIFIER,
    EXCLUDE,
    CONTEXT_BOOST
}
