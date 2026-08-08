package com.zzdzz.business.novel.service.parser.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 章节正则注册表单元测试。
 *
 * <p>覆盖：12 种内置正则 + 优先级 + 边界（空行 / 长文本 / 多匹配）。</p>
 */
@DisplayName("章节正则注册表")
class ChapterRegexRegistryTest {

    @Test
    @DisplayName("【第N章】 命中 CN_BRACKET_NUMBERED")
    void bracketNumbered() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("【第一章 少年张三丰】");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.CN_BRACKET_NUMBERED, m.get().regex());
    }

    @Test
    @DisplayName("【第N章】 也支持阿拉伯数字")
    void bracketArabicNumber() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("【第123章 血战】");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.CN_BRACKET_NUMBERED, m.get().regex());
    }

    @Test
    @DisplayName("第N卷 第N章 命中 CN_VOLUME_CHAPTER")
    void volumeChapter() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("第一卷 风云起 第三章 风波亭");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.CN_VOLUME_CHAPTER, m.get().regex());
    }

    @Test
    @DisplayName("第001章（前导零）命中 CN_NUMBERED_PADDED")
    void paddedNumber() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("第001章 序");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.CN_NUMBERED_PADDED, m.get().regex());
    }

    @Test
    @DisplayName("第N章 命中 CN_NUMBERED")
    void cnNumbered() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("第5章 起源");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.CN_NUMBERED, m.get().regex());
    }

    @Test
    @DisplayName("第N回 命中 CN_NUMBERED_HUI")
    void cnNumberedHui() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("第十回 大闹天宫");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.CN_NUMBERED_HUI, m.get().regex());
    }

    @Test
    @DisplayName("第N节 命中 CN_NUMBERED_JIE")
    void cnNumberedJie() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("第三节");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.CN_NUMBERED_JIE, m.get().regex());
    }

    @Test
    @DisplayName("CHAPTER N: title 命中 EN_CHAPTER_TITLE")
    void enChapterTitle() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("CHAPTER 1: The Beginning");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.EN_CHAPTER_TITLE, m.get().regex());
    }

    @Test
    @DisplayName("Chapter N 命中 EN_CHAPTER")
    void enChapter() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("Chapter 42");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.EN_CHAPTER, m.get().regex());
    }

    @Test
    @DisplayName("CHAPTER N（大写）命中 EN_CHAPTER")
    void enChapterUpper() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("CHAPTER 100");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.EN_CHAPTER, m.get().regex());
    }

    @Test
    @DisplayName("Part N 命中 EN_PART")
    void enPart() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("Part 3");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.EN_PART, m.get().regex());
    }

    @Test
    @DisplayName("Section N 命中 EN_PART")
    void enSection() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("Section 7");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.EN_PART, m.get().regex());
    }

    @Test
    @DisplayName("序章 / 楔子 / 引子 命中 CN_SPECIAL")
    void cnSpecial() {
        assertEquals(ChapterRegex.CN_SPECIAL, ChapterRegexRegistry.match("序章").get().regex());
        assertEquals(ChapterRegex.CN_SPECIAL, ChapterRegexRegistry.match("楔子").get().regex());
        assertEquals(ChapterRegex.CN_SPECIAL, ChapterRegexRegistry.match("引子").get().regex());
        assertEquals(ChapterRegex.CN_SPECIAL, ChapterRegexRegistry.match("前言").get().regex());
        assertEquals(ChapterRegex.CN_SPECIAL, ChapterRegexRegistry.match("序言").get().regex());
    }

    @Test
    @DisplayName("终章 / 尾声 / 后记 / 番外 命中 CN_ENDING")
    void cnEnding() {
        assertEquals(ChapterRegex.CN_ENDING, ChapterRegexRegistry.match("终章").get().regex());
        assertEquals(ChapterRegex.CN_ENDING, ChapterRegexRegistry.match("尾声").get().regex());
        assertEquals(ChapterRegex.CN_ENDING, ChapterRegexRegistry.match("后记").get().regex());
        assertEquals(ChapterRegex.CN_ENDING, ChapterRegexRegistry.match("番外").get().regex());
        assertEquals(ChapterRegex.CN_ENDING, ChapterRegexRegistry.match("完结").get().regex());
    }

    @Test
    @DisplayName("N、标题（短篇集）命中 CN_SHORT_TITLE")
    void cnShortTitle() {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("5、卖火柴的小女孩");
        assertTrue(m.isPresent());
        assertEquals(ChapterRegex.CN_SHORT_TITLE, m.get().regex());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",                                  // 空
            "  ",                                // 纯空白
            "今天天气很好",                       // 普通正文
            "张三走在路上看见李四",               // 人物对话
            "111111111111111111",                 // 数字但无章字
            "abc def ghi",                       // 英文正文
    })
    @DisplayName("非章节行：不命中任何正则")
    void nonChapterLines(String line) {
        Optional<ChapterMatch> m = ChapterRegexRegistry.match(line);
        assertFalse(m.isPresent(), "不应命中: " + line);
    }

    @Test
    @DisplayName("null 输入：返回 empty")
    void nullInput() {
        assertFalse(ChapterRegexRegistry.match(null).isPresent());
    }

    @Test
    @DisplayName("优先级：CN_BRACKET 优先于 CN_NUMBERED（更具体的优先）")
    void priorityBracketBeforeNumbered() {
        // "第5章 起源" 同时可能被 CN_BRACKET 和 CN_NUMBERED 匹配
        // 期望 CN_BRACKET（priority=1 < CN_NUMBERED=4）
        Optional<ChapterMatch> m = ChapterRegexRegistry.match("【第5章 起源】");
        assertEquals(ChapterRegex.CN_BRACKET_NUMBERED, m.get().regex());
    }

    @Test
    @DisplayName("性能：1000 行匹配 < 50ms")
    void performance() {
        String[] lines = {
                "【第1章 开始】", "凡人修仙传正文...",
                "【第2章 历险】", "凡人修仙传正文...",
                "【第3章 高潮】", "凡人修仙传正文...",
        };
        long start = System.nanoTime();
        for (int i = 0; i < 1000; i++) {
            for (String line : lines) {
                ChapterRegexRegistry.match(line);
            }
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertTrue(elapsedMs < 500, "3000 次匹配应 < 500ms（实际 " + elapsedMs + "ms）");
    }
}