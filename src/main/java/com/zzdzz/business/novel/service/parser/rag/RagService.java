package com.zzdzz.business.novel.service.parser.rag;

import java.util.List;

/**
 * 小说解析 - RAG 检索门面接口。
 *
 * <h2>设计定位</h2>
 * <p>面向业务层（如章纲生成、人物提取等 LLM 调用场景）暴露"索引 + 检索"最小接口集，
 * 屏蔽底层实现差异：</p>
 * <ul>
 *   <li><b>M1（当前）</b>：BM25 关键词召回（{@link com.zzdzz.business.novel.service.parser.rag.impl.Bm25RagService}）</li>
 *   <li><b>M3</b>：向量语义召回（pgvector 余弦相似度）</li>
 * </ul>
 *
 * <h2>切换路径</h2>
 * <p>通过 {@code @ConditionalOnProperty(name = "novel.parse.rag.engine", havingValue = "bm25")}
 * 或 {@code "vector"} 在 Spring 容器中选择实现，<b>业务调用方代码零改动</b>。</p>
 *
 * <h2>生命周期</h2>
 * <ul>
 *   <li>{@link #indexDocument(long, String)} - 单分片索引（章纲生成完成后调用）</li>
 *   <li>{@link #removeDocument(long)} - 单分片删除（章节被合并/删除时调用）</li>
 *   <li>{@link #clearByJob(long)} - 整个解析任务的索引清除（任务删除时调用）</li>
 * </ul>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public interface RagService {

    /**
     * 索引一个文档分片（内部 tokenize）。
     *
     * <p>适用于"从 DB 读出 chunkText 后索引"的场景；高频写入路径建议用
     * {@link #indexDocument(long, java.util.List)} 跳过重复 tokenize。</p>
     *
     * @param chunkId   分片 ID（对应 {@code novel_parse_chapter_rag.id}）
     * @param chunkText 分片文本
     */
    void indexDocument(long chunkId, String chunkText);

    /**
     * 索引一个文档分片（传入已分词的 token，跳过内部 tokenize）。
     *
     * <p>适用于"已分词 → 写库 → 索引"的管道化场景，避免重复计算。</p>
     *
     * @param chunkId 分片 ID
     * @param tokens  已分词结果
     */
    void indexDocument(long chunkId, List<String> tokens);

    /**
     * 从索引中删除一个文档分片。
     *
     * @param chunkId 分片 ID
     * @return true=存在并已删除 false=不在索引中
     */
    boolean removeDocument(long chunkId);

    /**
     * 检索 Top-K 相关分片。
     *
     * @param query 查询文本（内部 tokenize）
     * @param topK  返回 Top-K（K &gt; 0）
     * @return 按得分降序的 Top-K 命中列表（空列表表示无匹配）
     */
    List<RagSearchResult> search(String query, int topK);

    /**
     * 检索 Top-K 相关分片（传入已分词的 token）。
     *
     * @param queryTokens 查询分词结果
     * @param topK        返回 Top-K
     * @return 按得分降序的 Top-K 命中列表
     */
    List<RagSearchResult> search(List<String> queryTokens, int topK);

    /**
     * 清除指定解析任务的所有索引。
     *
     * <p>在解析任务被删除时调用，释放内存 + 持久化标记。</p>
     *
     * @param jobId 解析任务 ID
     */
    void clearByJob(long jobId);

    /**
     * 当前实现引擎（用于监控 / 调试 / 测试断言）。
     *
     * @return {@code "bm25"} 或 {@code "vector"}
     */
    String engine();
}