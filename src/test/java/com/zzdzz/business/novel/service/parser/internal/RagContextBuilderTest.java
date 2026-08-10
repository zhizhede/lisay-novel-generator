package com.zzdzz.business.novel.service.parser.internal;

import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.service.parser.rag.RagSearchResult;
import com.zzdzz.business.novel.service.parser.rag.RagService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * RAG 上下文构造器单元测试。
 */
@DisplayName("RagContextBuilder 上下文构造")
class RagContextBuilderTest {

    private RagService ragService;
    private RagContextBuilder builder;

    @BeforeEach
    void setUp() {
        ragService = mock(RagService.class);
        builder = new RagContextBuilder(ragService);
    }

    private NovelParseChapterDO chapter(String content) {
        NovelParseChapterDO ch = new NovelParseChapterDO();
        ch.setId(1L);
        ch.setChapterIndex(1);
        ch.setChapterTitle("第一章 测试");
        ch.setChapterContent(content);
        ch.setCharCount(content == null ? 0 : content.length());
        return ch;
    }

    @Test
    @DisplayName("短篇 <= 8000 字：全文走 userInput，headLines 必须为 null（防止 MAX_VAR_VALUE_CHARS=2000 触发）")
    void shortChapter() {
        String content = "a".repeat(5000);
        NovelParseChapterDO ch = chapter(content);

        ChapterOutlineContext ctx = builder.build(ch);

        assertEquals(5000, ctx.charCount());
        assertFalse(ctx.includeHeadTail());
        assertNull(ctx.headLines(), "短篇正文已通过 userInput 传入，headLines 必须保持 null，避免触发 2000 字校验");
        assertNull(ctx.tailLines());
        assertTrue(ctx.ragContext().isEmpty());
        verifyNoInteractions(ragService);
    }

    @Test
    @DisplayName("中篇 8000-30000 字：RAG top-5 + 不含首尾")
    void mediumChapter() {
        String content = "b".repeat(15000);
        NovelParseChapterDO ch = chapter(content);

        // mock RAG 返回 3 个命中
        when(ragService.search(anyString(), anyInt())).thenReturn(List.of(
                new RagSearchResult(100L, 0.95),
                new RagSearchResult(101L, 0.82),
                new RagSearchResult(102L, 0.71)
        ));

        ChapterOutlineContext ctx = builder.build(ch);

        assertEquals(15000, ctx.charCount());
        assertFalse(ctx.includeHeadTail());
        assertNull(ctx.headLines());
        assertEquals(3, ctx.ragContext().size(), "应命中 3 个 RAG 片段");
        verify(ragService).search(anyString(), eq(RagContextBuilder.MEDIUM_TOP_K));
    }

    @Test
    @DisplayName("超长篇 > 30000 字：RAG top-8 + 首 2000 + 尾 1000")
    void longChapter() {
        String content = "a".repeat(40_000);
        NovelParseChapterDO ch = chapter(content);

        when(ragService.search(anyString(), anyInt())).thenReturn(List.of(
                new RagSearchResult(100L, 0.95)
        ));

        ChapterOutlineContext ctx = builder.build(ch);

        assertTrue(ctx.charCount() > 30_000);
        assertTrue(ctx.includeHeadTail());
        assertNotNull(ctx.headLines());
        assertNotNull(ctx.tailLines());
        assertEquals(2000, ctx.headLines().length(), "头部应取 2000 字");
        assertEquals(1000, ctx.tailLines().length(), "尾部应取 1000 字");
        verify(ragService).search(anyString(), eq(RagContextBuilder.LONG_TOP_K));
    }

    @Test
    @DisplayName("RAG 返回空：上下文列表为空")
    void ragReturnsEmpty() {
        String content = "c".repeat(20000);
        NovelParseChapterDO ch = chapter(content);

        when(ragService.search(anyString(), anyInt())).thenReturn(List.of());

        ChapterOutlineContext ctx = builder.build(ch);

        assertTrue(ctx.ragContext().isEmpty());
    }

    @Test
    @DisplayName("null 章节内容：短篇路径，content=null")
    void nullContent() {
        NovelParseChapterDO ch = chapter(null);
        ChapterOutlineContext ctx = builder.build(ch);
        assertEquals(0, ctx.charCount());
        assertNull(ctx.headLines());
        assertTrue(ctx.ragContext().isEmpty());
    }

    @Test
    @DisplayName("边界 8000 字：临界值走短篇（<= 8000）")
    void boundary8000() {
        String content = "a".repeat(8000);
        NovelParseChapterDO ch = chapter(content);
        ChapterOutlineContext ctx = builder.build(ch);
        assertFalse(ctx.includeHeadTail());
        verifyNoInteractions(ragService);
    }

    @Test
    @DisplayName("边界 30000 字：临界值走中篇（<= 30000）")
    void boundary30000() {
        String content = "a".repeat(30_000);
        NovelParseChapterDO ch = chapter(content);
        when(ragService.search(anyString(), anyInt())).thenReturn(List.of());
        ChapterOutlineContext ctx = builder.build(ch);
        assertFalse(ctx.includeHeadTail());
    }
}