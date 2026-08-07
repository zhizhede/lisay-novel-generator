package com.zzdzz.business.novel.service.parser.rag.impl;

import com.zzdzz.business.novel.persistence.entity.NovelParseChapterRagDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterRagMapper;
import com.zzdzz.business.novel.service.parser.rag.RagSearchResult;
import com.zzdzz.business.novel.service.parser.rag.bm25.Bm25Tokenizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/**
 * RAG 门面（Bm25RagService 实现）单元测试。
 *
 * <p>使用 Mockito mock {@link NovelParseChapterRagMapper}，验证：
 * <ul>
 *   <li>indexDocument 内存索引 + DB 标记正确</li>
 *   <li>removeDocument 内存清理 + chunkToJob 映射清理</li>
 *   <li>search 返回 RAG 门面结果</li>
 *   <li>clearByJob 反向清理</li>
 *   <li>engine() 返回 "bm25"</li>
 * </ul>
 */
@DisplayName("Bm25RagService 门面")
class Bm25RagServiceTest {

    private NovelParseChapterRagMapper ragMapper;
    private Bm25RagService service;

    @BeforeEach
    void setUp() {
        ragMapper = mock(NovelParseChapterRagMapper.class);
        service = new Bm25RagService(ragMapper);
    }

    @Test
    @DisplayName("indexDocument(chunkId, text)：内部 tokenize + 写 DB 标记")
    void indexDocumentFromText() {
        // mock DB 行为：selectById 返回 jobId=100
        NovelParseChapterRagDO rag = new NovelParseChapterRagDO();
        rag.setId(1L);
        rag.setJobId(100L);
        when(ragMapper.selectById(1L)).thenReturn(rag);

        service.indexDocument(1L, "凡人修仙传");

        // 验证：内存索引命中
        List<RagSearchResult> hits = service.search("凡人", 10);
        assertEquals(1, hits.size());
        assertEquals(1L, hits.get(0).chunkId());
        assertTrue(hits.get(0).score() > 0);

        // 验证：DB update 被调用（vectorStatus=1 + lastIndexedTime + chunkTokens）
        verify(ragMapper, atLeastOnce()).updateById(any(NovelParseChapterRagDO.class));
        verify(ragMapper).selectById(1L);
    }

    @Test
    @DisplayName("indexDocument(chunkId, tokens)：跳过 tokenize")
    void indexDocumentFromTokens() {
        NovelParseChapterRagDO rag = new NovelParseChapterRagDO();
        rag.setId(2L);
        rag.setJobId(100L);
        when(ragMapper.selectById(2L)).thenReturn(rag);

        List<String> tokens = Bm25Tokenizer.tokenize("凡人修仙");
        service.indexDocument(2L, tokens);

        List<RagSearchResult> hits = service.search("凡人", 10);
        assertEquals(1, hits.size());
        verify(ragMapper).selectById(2L);
    }

    @Test
    @DisplayName("indexDocument：DB 拿不到记录时降级为'只索引不追踪'")
    void indexDocumentWhenDbEmpty() {
        when(ragMapper.selectById(anyLong())).thenReturn(null);

        service.indexDocument(999L, "凡人");

        // 内存仍索引
        assertEquals(1, service.search("凡人", 10).size());
        // 但不调用 update（因为没有 rag 对象）
        verify(ragMapper, never()).updateById(any(NovelParseChapterRagDO.class));
    }

    @Test
    @DisplayName("indexDocument 空文本 / 空 tokens：跳过且不报错")
    void indexEmptyContent() {
        service.indexDocument(1L, "");
        service.indexDocument(1L, (List<String>) null);
        service.indexDocument(1L, List.of());

        // 内存索引应为空（都跳过了）
        assertEquals(0, service.search("凡人", 10).size());
    }

    @Test
    @DisplayName("removeDocument：内存清理 + chunkToJob 清理")
    void removeDocument() {
        NovelParseChapterRagDO rag = new NovelParseChapterRagDO();
        rag.setId(1L);
        rag.setJobId(100L);
        when(ragMapper.selectById(1L)).thenReturn(rag);
        service.indexDocument(1L, "凡人");

        assertEquals(1, service.search("凡人", 10).size());

        boolean removed = service.removeDocument(1L);
        assertTrue(removed);
        assertEquals(0, service.search("凡人", 10).size());

        // 重复 remove → false
        assertFalse(service.removeDocument(1L));
    }

    @Test
    @DisplayName("search：空 query / topK<=0 返回空")
    void searchBoundary() {
        assertTrue(service.search((String) null, 10).isEmpty());
        assertTrue(service.search("", 10).isEmpty());
        assertTrue(service.search("凡人", 0).isEmpty());
        assertTrue(service.search("凡人", -1).isEmpty());
    }

    @Test
    @DisplayName("clearByJob：清理指定 jobId 的所有 chunks")
    void clearByJob() {
        // job 100 有 chunks 1, 2
        NovelParseChapterRagDO rag1 = new NovelParseChapterRagDO();
        rag1.setId(1L);
        rag1.setJobId(100L);
        NovelParseChapterRagDO rag2 = new NovelParseChapterRagDO();
        rag2.setId(2L);
        rag2.setJobId(100L);
        when(ragMapper.selectById(1L)).thenReturn(rag1);
        when(ragMapper.selectById(2L)).thenReturn(rag2);
        // job 200 有 chunk 3
        NovelParseChapterRagDO rag3 = new NovelParseChapterRagDO();
        rag3.setId(3L);
        rag3.setJobId(200L);
        when(ragMapper.selectById(3L)).thenReturn(rag3);

        service.indexDocument(1L, "凡人修仙");
        service.indexDocument(2L, "凡人故事");
        service.indexDocument(3L, "凡人日常");

        assertEquals(3, service.search("凡人", 10).size());

        // 清理 job 100
        service.clearByJob(100L);

        // 只剩 job 200 的 chunk 3
        List<RagSearchResult> hits = service.search("凡人", 10);
        assertEquals(1, hits.size());
        assertEquals(3L, hits.get(0).chunkId());
    }

    @Test
    @DisplayName("engine() 返回 'bm25'")
    void engine() {
        assertEquals("bm25", service.engine());
    }
}