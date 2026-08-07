package com.zzdzz.business.novel.service.parser.rag.bm25;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * BM25 倒排索引单元测试。
 *
 * <p>覆盖：基础索引/检索/排序、IDF 计算、文档长度归一化、删除、并发读写、边界条件。
 */
@DisplayName("BM25 倒排索引")
class Bm25IndexTest {

    private Bm25Index index;

    @BeforeEach
    void setUp() {
        index = new Bm25Index();
    }

    @Test
    @DisplayName("基础流程：add 3 个文档 → search 命中相关文档")
    void basicIndexAndSearch() {
        // 文档 1：完全包含 query
        index.addDocument(1L, Bm25Tokenizer.tokenize("凡人修仙传"));
        // 文档 2：部分包含
        index.addDocument(2L, Bm25Tokenizer.tokenize("凡人故事"));
        // 文档 3：完全不包含
        index.addDocument(3L, Bm25Tokenizer.tokenize("猫猫狗狗"));

        List<Bm25ScoreDoc> hits = index.search(Bm25Tokenizer.tokenize("凡人"), 10);
        assertEquals(2, hits.size(), "应命中 2 个包含 '凡人' 的文档");
        // 文档 1（双字 bigram "凡人" 命中 1 次）应排在文档 2（"凡人" 单字 + bigram 命中）前
        //   文档 1：凡人单字 1次 + bigram 凡人 1次 = 2 次（"凡人" 算 2 个 token 命中）
        //   文档 2：凡人单字 1次 + bigram 凡人 1次（"凡人故事"）= 2 次
        //   文档 1 长度 6 token（凡/人/凡人/人修/修仙/仙传），文档 2 长度 4 token
        //   长度归一化：文档 2 较短，得分应该更高（同等 tf 情况下）
        //   → 文档 2 应排第 1
        Bm25ScoreDoc first = hits.get(0);
        Bm25ScoreDoc second = hits.get(1);
        assertEquals(2L, first.docId(), "文档 2 因长度更短得分更高");
        assertEquals(1L, second.docId());
        assertTrue(first.score() > second.score(), "第 1 名得分应严格大于第 2 名");
    }

    @Test
    @DisplayName("检索：Top-K 截断")
    void topKLimit() {
        for (int i = 0; i < 100; i++) {
            index.addDocument(i, Bm25Tokenizer.tokenize("凡人修仙 第" + i + "章"));
        }
        List<Bm25ScoreDoc> hits = index.search(Bm25Tokenizer.tokenize("凡人"), 5);
        assertEquals(5, hits.size(), "Top-K 应被截断到 5");
        for (int i = 1; i < hits.size(); i++) {
            assertTrue(hits.get(i - 1).score() >= hits.get(i).score(),
                    "排序应严格降序：hits[" + (i - 1) + "].score=" + hits.get(i - 1).score()
                            + " >= hits[" + i + "].score=" + hits.get(i).score());
        }
    }

    @Test
    @DisplayName("检索：空索引返回空列表")
    void searchEmptyIndex() {
        List<Bm25ScoreDoc> hits = index.search(Bm25Tokenizer.tokenize("凡人"), 10);
        assertNotNull(hits);
        assertTrue(hits.isEmpty());
    }

    @Test
    @DisplayName("检索：query 中所有词都不在索引中 → 返回空")
    void searchNoMatch() {
        index.addDocument(1L, Bm25Tokenizer.tokenize("凡人修仙"));
        List<Bm25ScoreDoc> hits = index.search(Bm25Tokenizer.tokenize("狗狗"), 10);
        assertTrue(hits.isEmpty());
    }

    @Test
    @DisplayName("检索：边界条件 null / empty / topK<=0")
    void searchBoundaryConditions() {
        index.addDocument(1L, Bm25Tokenizer.tokenize("凡人"));
        assertTrue(index.search((List<String>) null, 10).isEmpty());
        assertTrue(index.search(Collections.emptyList(), 10).isEmpty());
        assertTrue(index.search(Bm25Tokenizer.tokenize("凡人"), 0).isEmpty());
        assertTrue(index.search(Bm25Tokenizer.tokenize("凡人"), -1).isEmpty());
    }

    @Test
    @DisplayName("删除：removeDocument 后 search 不命中")
    void removeDocument() {
        index.addDocument(1L, Bm25Tokenizer.tokenize("凡人"));
        index.addDocument(2L, Bm25Tokenizer.tokenize("凡人故事"));
        assertEquals(2, index.search(Bm25Tokenizer.tokenize("凡人"), 10).size());

        boolean removed = index.removeDocument(1L);
        assertTrue(removed);

        List<Bm25ScoreDoc> hits = index.search(Bm25Tokenizer.tokenize("凡人"), 10);
        assertEquals(1, hits.size());
        assertEquals(2L, hits.get(0).docId());

        // 删除不存在的文档 → false
        assertFalse(index.removeDocument(999L));
    }

    @Test
    @DisplayName("addDocument 幂等性：同 docId 重复添加 = 覆盖")
    void addDocumentIdempotent() {
        index.addDocument(1L, Bm25Tokenizer.tokenize("凡人"));
        index.addDocument(1L, Bm25Tokenizer.tokenize("猫猫"));
        // 文档 1 现在只含"猫猫"，不命中"凡人"
        assertTrue(index.search(Bm25Tokenizer.tokenize("凡人"), 10).isEmpty());
        assertEquals(1, index.search(Bm25Tokenizer.tokenize("猫猫"), 10).size());
        assertEquals(1, index.size(), "docId 1 不应被算成两个文档");
    }

    @Test
    @DisplayName("addDocument 空 token 列表 = 不索引")
    void addEmptyTokens() {
        index.addDocument(1L, Collections.emptyList());
        assertEquals(0, index.size(), "空 tokens 不应被索引");
    }

    @Test
    @DisplayName("clear：清空所有索引")
    void clearAll() {
        for (int i = 0; i < 10; i++) {
            index.addDocument(i, Bm25Tokenizer.tokenize("凡人"));
        }
        assertEquals(10, index.size());
        index.clear();
        assertEquals(0, index.size());
        assertEquals(0.0, index.avgDocLength(), 1e-9);
        assertTrue(index.search(Bm25Tokenizer.tokenize("凡人"), 10).isEmpty());
    }

    @Test
    @DisplayName("IDF：罕见词得分更高")
    void idfRareWords() {
        // 文档 1-5 都包含 "普通"
        for (int i = 1; i <= 5; i++) {
            index.addDocument(i, Bm25Tokenizer.tokenize("普通文档 " + i));
        }
        // 文档 6 独有 "稀有"
        index.addDocument(6L, Bm25Tokenizer.tokenize("稀有文档"));

        // query "稀有" 应只命中文档 6
        List<Bm25ScoreDoc> hits = index.search(Bm25Tokenizer.tokenize("稀有"), 10);
        assertEquals(1, hits.size());
        assertEquals(6L, hits.get(0).docId());
        assertTrue(hits.get(0).score() > 0);
    }

    @Test
    @DisplayName("avgDocLength 动态计算正确")
    void avgDocLengthRecalc() {
        assertEquals(0.0, index.avgDocLength(), 1e-9);
        // "一二三" → 5 token：单字 [一,二,三] + bigram [一二,二三]
        index.addDocument(1L, Bm25Tokenizer.tokenize("一二三"));
        assertEquals(5.0, index.avgDocLength(), 1e-9);
        // "一二三四五六" → 11 token：单字 [一,二,三,四,五,六] + bigram [一二,二三,三四,四五,五六]
        index.addDocument(2L, Bm25Tokenizer.tokenize("一二三四五六"));
        assertEquals(8.0, index.avgDocLength(), 1e-9);
        index.removeDocument(1L);
        assertEquals(11.0, index.avgDocLength(), 1e-9);
    }

    @Test
    @DisplayName("自定义参数：k1=0 / b=0 边界合法")
    void customParameters() {
        assertDoesNotThrow(() -> new Bm25Index(0.0, 0.0));
        assertDoesNotThrow(() -> new Bm25Index(2.0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> new Bm25Index(-1.0, 0.5));
        assertThrows(IllegalArgumentException.class, () -> new Bm25Index(1.5, -0.1));
        assertThrows(IllegalArgumentException.class, () -> new Bm25Index(1.5, 1.5));
    }

    @Test
    @DisplayName("并发：读写同时进行不抛异常")
    void concurrentReadWrite() throws Exception {
        // 预填充
        for (int i = 0; i < 100; i++) {
            index.addDocument(i, Bm25Tokenizer.tokenize("凡人修仙 文档" + i));
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch latch = new CountDownLatch(8);
        // 4 写线程 + 4 读线程
        for (int t = 0; t < 4; t++) {
            final int tid = t;
            pool.submit(() -> {
                try {
                    for (int i = 0; i < 50; i++) {
                        index.addDocument(1000 + tid * 100 + i,
                                Bm25Tokenizer.tokenize("线程" + tid + " 文档" + i));
                    }
                } finally {
                    latch.countDown();
                }
            });
        }
        for (int t = 0; t < 4; t++) {
            pool.submit(() -> {
                try {
                    for (int i = 0; i < 50; i++) {
                        index.search(Bm25Tokenizer.tokenize("凡人"), 10);
                    }
                } finally {
                    latch.countDown();
                }
            });
        }
        assertTrue(latch.await(10, TimeUnit.SECONDS), "并发读写应在 10s 内完成");
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));
    }

    @Test
    @DisplayName("性能：1000 文档检索 < 100ms")
    void performance1000Docs() {
        List<String> dict = Arrays.asList("凡人", "修仙", "故事", "魔法", "校园", "战斗", "冒险", "日常");
        for (int i = 0; i < 1000; i++) {
            List<String> tokens = new ArrayList<>();
            for (int j = 0; j < 20; j++) {
                tokens.add(dict.get((i + j) % dict.size()));
            }
            index.addDocument(i, tokens);
        }
        long start = System.nanoTime();
        for (int q = 0; q < 100; q++) {
            index.search(Bm25Tokenizer.tokenize("凡人 修仙"), 10);
        }
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertTrue(elapsedMs < 1000, "100 次检索应 < 1s（实际 " + elapsedMs + "ms）");
    }
}