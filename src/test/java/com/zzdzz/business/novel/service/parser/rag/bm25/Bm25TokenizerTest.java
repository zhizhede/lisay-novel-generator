package com.zzdzz.business.novel.service.parser.rag.bm25;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BM25 分词器单元测试。
 *
 * <p><b>编码说明</b>：测试中涉及的中文字面量一律用 {@code String.valueOf((char) 0xXXXX)}
 * 构造，避免源代码文件编码歧义（如 UTF-8 BOM / GBK / GB2312 混用）影响 token 比较结果。</p>
 *
 * <p>覆盖：CJK bigram / 拉丁整词 / 混合 / 标点 / 空文本 / null / isCjk 判定。</p>
 */
@DisplayName("BM25 分词器")
class Bm25TokenizerTest {

    // === 中文字符常量（用 char hex 构造，规避源文件编码歧义）===
    private static final String FAN  = String.valueOf((char) 0x51E1);  // 凡
    private static final String REN  = String.valueOf((char) 0x4EBA);  // 人
    private static final String XIU  = String.valueOf((char) 0x4FEE);  // 修
    private static final String XIAN = String.valueOf((char) 0x4ED9);  // 仙
    private static final String SHI  = String.valueOf((char) 0x4E16);  // 世
    private static final String JIE  = String.valueOf((char) 0x754C);  // 界

    @Test
    @DisplayName("isCjk：CJK 字符判定正确（汉字/拉丁/数字/标点）")
    void isCjk() {
        // CJK 字符 true
        assertTrue(Bm25Tokenizer.isCjk(FAN.charAt(0)));
        assertTrue(Bm25Tokenizer.isCjk(JIE.charAt(0)));
        // 拉丁 false
        assertFalse(Bm25Tokenizer.isCjk('a'));
        assertFalse(Bm25Tokenizer.isCjk('Z'));
        // 数字 false
        assertFalse(Bm25Tokenizer.isCjk('1'));
        // 标点 false
        assertFalse(Bm25Tokenizer.isCjk(' '));
        assertFalse(Bm25Tokenizer.isCjk(','));
    }

    @Test
    @DisplayName("CJK 字符串：单字 + 相邻 bigram")
    void cjkBigramAndUnigram() {
        List<String> tokens = Bm25Tokenizer.tokenize(FAN + REN + XIU + XIAN);
        // 直接用 char 比较，绕开 String.contains 任何潜在问题
        char[] expectedUnigrams = {0x51E1, 0x4EBA, 0x4FEE, 0x4ED9};   // 凡人修仙
        for (char expected : expectedUnigrams) {
            boolean found = false;
            for (String t : tokens) {
                if (t.length() == 1 && t.charAt(0) == expected) {
                    found = true;
                    break;
                }
            }
            assertTrue(found, "期望包含单字 '" + Integer.toHexString(expected)
                    + "'，实际 tokens: " + tokens);
        }
        // bigram 比较
        String[] expectedBigrams = {
                FAN + REN, REN + XIU, XIU + XIAN   // 凡人 / 人修 / 修仙
        };
        for (String expected : expectedBigrams) {
            assertTrue(tokens.contains(expected), "期望包含 bigram '" + expected + "', 实际: " + tokens);
        }
    }

    @Test
    @DisplayName("CJK 字符串：句尾单字仍生成单字 token")
    void cjkOddLength() {
        List<String> tokens = Bm25Tokenizer.tokenize(FAN + REN);
        // 单字 + 1 个 bigram
        assertTrue(tokens.contains(FAN));
        assertTrue(tokens.contains(REN));
        assertTrue(tokens.contains(FAN + REN));
        assertEquals(3, tokens.size());
    }

    @Test
    @DisplayName("拉丁字符串：转小写 + 整词")
    void latinLowerCase() {
        List<String> tokens = Bm25Tokenizer.tokenize("Hello, World!");
        assertTrue(tokens.contains("hello"));
        assertTrue(tokens.contains("world"));
        // 验证不含原始大小写
        assertFalse(tokens.contains("Hello"));
    }

    @Test
    @DisplayName("数字字符串：作为整体保留")
    void digits() {
        List<String> tokens = Bm25Tokenizer.tokenize("第123章");
        // "第" 是 CJK 单字，"123" 是整词
        assertTrue(tokens.contains(String.valueOf((char) 0x7B2C)));  // 第
        assertTrue(tokens.contains("123"));
    }

    @Test
    @DisplayName("混合文本：CJK 段 + 拉丁段分别处理")
    void mixedText() {
        List<String> tokens = Bm25Tokenizer.tokenize("Hello " + SHI + JIE + " World");
        assertTrue(tokens.contains("hello"));
        assertTrue(tokens.contains("world"));
        // "世" 单字 + "界" 单字 + "世界" bigram
        assertTrue(tokens.contains(SHI));
        assertTrue(tokens.contains(JIE));
        assertTrue(tokens.contains(SHI + JIE));
    }

    @Test
    @DisplayName("标点符号：不生成 token")
    void punctuationSkipped() {
        // "凡人，修仙！"
        String input = FAN + REN + "," + XIU + XIAN + "!";
        List<String> tokens = Bm25Tokenizer.tokenize(input);
        // 内容 token 仍在
        assertTrue(tokens.contains(FAN + REN));
        assertTrue(tokens.contains(XIU + XIAN));
        // 不含原始标点（tokens 是 String 列表，所以 ',' '!' 不可能 == 任何 token）
        for (String t : tokens) {
            assertFalse(t.contains(","), "token 中不应含逗号: " + t);
            assertFalse(t.contains("!"), "token 中不应含感叹号: " + t);
        }
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("null / 空输入：返回空列表")
    void nullOrEmpty(String input) {
        List<String> tokens = Bm25Tokenizer.tokenize(input);
        assertNotNull(tokens);
        assertTrue(tokens.isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {"   ", "\n\t", ",,;;!?", "1234567890"})
    @DisplayName("纯空白 / 纯标点 / 纯数字：合理处理")
    void degenerateInputs(String input) {
        List<String> tokens = Bm25Tokenizer.tokenize(input);
        assertNotNull(tokens);
        // 纯空白/纯标点 → 0 token
        if (input.matches("[,;!?\\s]+")) {
            assertTrue(tokens.isEmpty(), "纯标点 / 纯空白应无 token，实际: " + tokens);
        }
        // 纯数字 → 1 个整词 token
        if (input.matches("\\d+")) {
            assertEquals(1, tokens.size());
            assertEquals(input, tokens.get(0));
        }
    }

    @ParameterizedTest
    @CsvSource({
            "'hello world', 'hello'",
            "'hello world', 'world'",
            "'foo123 bar456', 'foo123'",
            "'foo123 bar456', 'bar456'",
    })
    @DisplayName("拉丁：整词正确切分")
    void latinWords(String input, String expected) {
        List<String> tokens = Bm25Tokenizer.tokenize(input);
        assertTrue(tokens.contains(expected), "期望 " + expected + " 在分词结果中，实际: " + tokens);
    }
}