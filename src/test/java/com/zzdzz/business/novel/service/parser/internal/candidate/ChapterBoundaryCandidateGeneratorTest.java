package com.zzdzz.business.novel.service.parser.internal.candidate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Layer 1 候选生成器单元测试。
 *
 * <p>覆盖 v0.1 已实现路径：
 * <ul>
 *   <li>Registry 单行扫描（IDENTIFIER 类规则）</li>
 *   <li>SHORT_STORY_TITLE 自定义扫描</li>
 *   <li>IN_TOC_SECTION / SHORT_BODY_AFTER_TITLE 排除</li>
 *   <li>SHORT_STORY_COLLECTION_BOOST 加成</li>
 *   <li>排序 + chapterIndex 重编号 + endOffset 计算</li>
 *   <li>边界：null / 空 / 单行</li>
 * </ul>
 *
 * <p>Phase 2 用例（INTERNAL_SUB_SECTION / CN_NUMERIC_STANDALONE 等）暂未实现，
 * 见设计稿 §6 测试矩阵 U-04 / U-08 / U-09。</p>
 *
 * <p><b>注意</b>：v0.1 测试数据全部用 String.join / String.repeat 拼接，避开 Java text block 的 8 空格缩进对 SHORT_STORY_TITLE_LINE 匹配的副作用。</p>
 *
 * @author novel-generator
 * @since 2026-08-09 (Layer 1 v0.1)
 */
@DisplayName("Layer 1 章节边界候选生成器")
class ChapterBoundaryCandidateGeneratorTest {

    private final ChapterBoundaryCandidateGenerator gen = ChapterBoundaryCandidateGenerator.INSTANCE;

    /**
     * 标准 SHORT_BODY >= 200 字符正文模板（v0.1 fix）：
     * 单行 = "甲乙丙丁戊己庚辛壬癸"（10 字符）× .repeat(25) = 250 字符。
     * 用 .repeat() 便于调整精度（避免中英标点混排长度统计误差）。
     */
    private static final String BODY_OVER_200 = "甲乙丙丁戊己庚辛壬癸".repeat(25);

    /**
     * 标准 SHORT_STORY >= 500 字符正文模板（\"\" + \"B\"x600）。
     */
    private static final String BODY_OVER_500 = "甲".repeat(600);

    // ===== 阶段 A：IDENTIFIER via Registry =====

    @Test
    @DisplayName("U-01 标准长篇「第 N 章」全部命中 CN_NUMBERED")
    void longNovel_numberedChapters() {
        String text = longNovelSample();
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        assertEquals(3, cs.size(), "期望 3 条候选");
        // ChapterMatch.title 返回整段匹配（"第1章 楔子"），非纯标题
        assertEquals("第1章 楔子", cs.get(0).getTitle());
        // CN_NUMBERED baseScore=88
        assertEquals(88, cs.get(1).getConfidence(), "CN_NUMBERED baseScore");
    }

    @Test
    @DisplayName("U-02 【第N章】与「第N章」形态不混淆")
    void bracketVsPlain() {
        String text = String.join("\n",
                "【第1章 壹】",
                "",
                BODY_OVER_200,
                "",
                "第2章 贰",
                "",
                BODY_OVER_200,
                ""
        );
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        assertEquals(2, cs.size());
        assertTrue(containsRuleInEvidence(cs.get(0), CandidateRule.CN_BRACKET_NUMBERED));
        assertTrue(containsRuleInEvidence(cs.get(1), CandidateRule.CN_NUMBERED));
    }

    // ===== 阶段 C：SHORT_STORY_TITLE 自定义 =====

    @Test
    @DisplayName("U-05 短篇集：4 篇识别为 SHORT_STORY_TITLE")
    void shortStoryCollection_khulhu() {
        String text = shortStoryCollectionSample();
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        // 4 个 SHORT_STORY_TITLE 都应进入候选且 confidence > 0
        long shortStoryCount = cs.stream()
                .filter(c -> c.getConfidence() > 0)
                .filter(c -> containsRuleInEvidence(c, CandidateRule.SHORT_STORY_TITLE))
                .count();
        assertEquals(4, shortStoryCount, "短篇集应有 4 个 SHORT_STORY_TITLE 命中");
    }

    @Test
    @DisplayName("U-05b 短文集加成：≥3 个 SHORT_STORY_TITLE 时每个 +15")
    void shortStoryCollection_boost() {
        String text = shortStoryCollectionSample();
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        // baseScore=75，加成后=90
        for (ChapterBoundaryCandidate c : cs) {
            if (containsRuleInEvidence(c, CandidateRule.SHORT_STORY_TITLE)
                    && c.getConfidence() > 0) {
                assertEquals(90, c.getConfidence(),
                        "加成后 SHORT_STORY_TITLE 应为 75 + 15 = 90，实际=" + c.getConfidence());
            }
        }
    }

    @Test
    @DisplayName("U-05c 单个 SHORT_STORY_TITLE 命中（无加成）")
    void singleShortStory_noBoost() {
        String text = String.join("\n",
                "大 衮",
                "",
                BODY_OVER_500,
                ""
        );
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        assertEquals(1, cs.size());
        assertTrue(containsRuleInEvidence(cs.get(0), CandidateRule.SHORT_STORY_TITLE));
        // 单个不上加成，保持 75
        assertEquals(75, cs.get(0).getConfidence(), "单个短篇不上加成");
    }

    // ===== 阶段 E：EXCLUDE 排除规则 =====

    @Test
    @DisplayName("U-03 TOC 区段排除：目录条目被 EXCLUDE，置信度归零")
    void tocExclusion() {
        String text = buildTextWithToc();
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        long tocExcluded = cs.stream()
                .filter(c -> c.getConfidence() == 0)
                .filter(c -> containsRuleInEvidence(c, CandidateRule.IN_TOC_SECTION))
                .count();
        assertTrue(tocExcluded >= 4,
                "目录段内的 5 个第N章条目应全部被 IN_TOC_SECTION 触发，actual=" + tocExcluded);
    }

    @Test
    @DisplayName("U-05d SHORT_BODY_AFTER_TITLE：候选后正文太短 → 排除")
    void shortBodyExclusion() {
        String text = String.join("\n",
                "第1章 开始",
                "",
                "一行短正文。",
                ""
        );
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        assertEquals(1, cs.size());
        assertEquals(0, cs.get(0).getConfidence());
        assertTrue(containsRuleInEvidence(cs.get(0), CandidateRule.SHORT_BODY_AFTER_TITLE));
    }

    // ===== 阶段 G：排序 + 重排 =====

    @Test
    @DisplayName("U-07 chapterIndex 重编号：升序排序并 1..N 编号")
    void renumbering() {
        String text = String.join("\n",
                "第2章 二",
                "",
                BODY_OVER_200,
                "",
                "第1章 一",
                "",
                BODY_OVER_200,
                "",
                "第3章 三",
                "",
                BODY_OVER_200,
                ""
        );
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        assertEquals(3, cs.size());
        assertEquals(1, cs.get(0).getChapterIndex());
        assertEquals(2, cs.get(1).getChapterIndex());
        assertEquals(3, cs.get(2).getChapterIndex());
        assertTrue(cs.get(0).getStartOffset() < cs.get(1).getStartOffset());
        assertTrue(cs.get(1).getStartOffset() < cs.get(2).getStartOffset());
    }

    @Test
    @DisplayName("U-07b endOffset 计算：每条候选的 end 等于下一条 start 或 fullText.length()")
    void endOffsetComputation() {
        String text = String.join("\n",
                "第1章 一",
                "",
                BODY_OVER_200,
                "",
                "第2章 二",
                "",
                BODY_OVER_200,
                ""
        );
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        assertEquals(2, cs.size());
        assertEquals(cs.get(1).getStartOffset(), cs.get(0).getEndOffset(),
                "候选[0].end 应 = 候选[1].start");
        assertEquals(text.length(), cs.get(1).getEndOffset(),
                "最后一条候选 end 应 = fullText.length()");
    }

    // ===== 边界 =====

    @Test
    @DisplayName("U-06a null 输入返回空列表，不抛异常")
    void nullInput() {
        assertDoesNotThrow(() -> {
            List<ChapterBoundaryCandidate> cs = gen.generate(null);
            assertNotNull(cs);
            assertTrue(cs.isEmpty());
        });
    }

    @Test
    @DisplayName("U-06b 空字符串返回空列表")
    void emptyInput() {
        List<ChapterBoundaryCandidate> cs = gen.generate("");
        assertNotNull(cs);
        assertTrue(cs.isEmpty());
    }

    @Test
    @DisplayName("U-06c 单行无章节标记 → 无候选")
    void singleLineNoChapter() {
        String text = "这是一个没有章节标记的段落。整个文件只有这一段文字。";
        List<ChapterBoundaryCandidate> cs = gen.generate(text);
        assertTrue(cs.isEmpty());
    }

    // ===== helpers =====

    private static boolean containsRuleInEvidence(ChapterBoundaryCandidate c, CandidateRule rule) {
        if (c.getEvidence() == null) return false;
        for (RuleHit h : c.getEvidence()) {
            if (h.rule() == rule) return true;
        }
        return false;
    }

    /**
     * 标准长篇样本：3 章，每章后接足够正文避免 SHORT_BODY 触发。
     */
    private static String longNovelSample() {
        return String.join("\n",
                "第1章 楔子",
                "",
                BODY_OVER_200,
                "",
                "第2章 旅途",
                "",
                BODY_OVER_200,
                "",
                "第3章 相遇",
                "",
                BODY_OVER_200,
                ""
        );
    }

    /**
     * 4 篇克苏鲁式短篇集样本：每篇 ≥ 600 字符触发 SHORT_STORY_TITLE。
     */
    private static String shortStoryCollectionSample() {
        return String.join("\n",
                "大 衮",
                "",
                BODY_OVER_500,
                "",
                "塞勒菲斯",
                "",
                BODY_OVER_500,
                "",
                "异乡人",
                "",
                BODY_OVER_500,
                "",
                "墙中之鼠",
                "",
                BODY_OVER_500,
                ""
        );
    }

    /**
     * 含 TOC 段 + 真实正文：TOC 标题行 + 5 个目录条目（全部被 EXCLUDE）+ 2 个真实章节。
     */
    private static String buildTextWithToc() {
        return String.join("\n",
                "目  录",
                "",
                "第 1 章 序",
                "第 2 章 旅程",
                "第 3 章 相遇",
                "第 4 章 战斗",
                "第 5 章 结局",
                "",
                "第1章 真实开始",
                "",
                BODY_OVER_200,
                BODY_OVER_200,
                "",
                "第2章 下一段",
                "",
                BODY_OVER_200,
                BODY_OVER_200,
                ""
        );
    }
}
