package com.zzdzz.business.novel.service.parser.internal;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 章节正则注册表（管理 12 种内置正则）。
 *
 * <h2>匹配策略</h2>
 * <p>按 {@link ChapterRegex#priority()} 从小到大顺序匹配（更具体的优先）。
 * 单行只命中一次，命中后立即返回，避免多重匹配。</p>
 *
 * <h2>为什么不用自动探测</h2>
 * <p>设计文档提到"自动探测"，但实际章节标题在小说文本中具有强模式特征
 * （前导数字 + 章/回/节 + 后续标题），规则化匹配召回率已接近 100%，
 * 自动探测作为兜底（M2.7 接入：剩余未命中行进入 LLM 探测模式）。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public final class ChapterRegexRegistry {

    /** 编译后的 Pattern 缓存（按 enum 顺序保证 priority） */
    private static final ChapterRegex[] SORTED = sortedByPriority();

    private ChapterRegexRegistry() {
    }

    /**
     * 匹配一行，返回第一个命中的章节信息。
     *
     * @param line 单行文本
     * @return 命中结果（未命中返回 {@link Optional#empty()}）
     */
    public static Optional<ChapterMatch> match(String line) {
        if (line == null || line.isEmpty()) {
            return Optional.empty();
        }
        for (ChapterRegex regex : SORTED) {
            Pattern p = Pattern.compile(regex.regex());
            Matcher m = p.matcher(line);
            if (m.find()) {
                return Optional.of(new ChapterMatch(
                        regex,
                        0,           // chapterNo 由调用方维护
                        line.substring(m.start(), m.end()).trim(),
                        line,
                        m.start(),
                        m.end()
                ));
            }
        }
        return Optional.empty();
    }

    /**
     * 按 priority 升序排列。
     */
    private static ChapterRegex[] sortedByPriority() {
        return java.util.Arrays.stream(ChapterRegex.values())
                .sorted((a, b) -> Integer.compare(a.priority(), b.priority()))
                .toArray(ChapterRegex[]::new);
    }
}