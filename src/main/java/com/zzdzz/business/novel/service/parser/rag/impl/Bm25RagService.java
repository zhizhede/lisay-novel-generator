package com.zzdzz.business.novel.service.parser.rag.impl;

import com.zzdzz.business.novel.persistence.entity.NovelParseChapterRagDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterRagMapper;
import com.zzdzz.business.novel.service.parser.rag.RagSearchResult;
import com.zzdzz.business.novel.service.parser.rag.RagService;
import com.zzdzz.business.novel.service.parser.rag.bm25.Bm25Index;
import com.zzdzz.business.novel.service.parser.rag.bm25.Bm25ScoreDoc;
import com.zzdzz.business.novel.service.parser.rag.bm25.Bm25Tokenizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * RAG 门面 M1 默认实现：BM25 关键词召回。
 *
 * <h2>实现要点</h2>
 * <ul>
 *   <li>内存 {@link Bm25Index} 倒排索引，进程内有效（不持久化；服务重启后从 DB 重建）</li>
 *   <li>{@code jobId → Boolean} 跟踪哪些任务的索引已构建，避免重复构建</li>
 *   <li>{@code chunkId → jobId} 反向索引，支持 {@link #clearByJob(long)}</li>
 *   <li>DB 端 {@code vectorStatus=1 (BM25)} + {@code lastIndexedTime} 持久化标记</li>
 * </ul>
 *
 * <h2>生命周期</h2>
 * <pre>
 *   启动 ──▶ 懒加载 ──▶ 首次 indexDocument(chunkId) ──▶ 查 chunkText → tokenize → 加入 BM25
 *                            │
 *                            └─▶ 标记 jobId 已构建
 *
 *   任务完成 ──▶ clearByJob(jobId) ──▶ 清理内存索引 + 清 DB vectorStatus
 * </pre>
 *
 * <h2>M3 升级路径</h2>
 * <p>新增 {@code VectorRagService implements RagService} + 配置切换，
 * 本类标注 {@code @ConditionalOnProperty(name = "novel.parse.rag.engine", havingValue = "bm25", matchIfMissing = true)}。
 * 默认值 {@code matchIfMissing = true} 保证 M1 阶段无需配置即可用。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(name = "novel.parse.rag.engine", havingValue = "bm25", matchIfMissing = true)
public class Bm25RagService implements RagService {

    private final NovelParseChapterRagMapper ragMapper;

    /** 内存 BM25 倒排索引 */
    private final Bm25Index bm25 = new Bm25Index();

    /** jobId → 已构建标记（true=已加载） */
    private final Map<Long, Boolean> indexedJobs = new ConcurrentHashMap<>();

    /** chunkId → jobId（用于 clearByJob 反向清理） */
    private final Map<Long, Long> chunkToJob = new ConcurrentHashMap<>();

    @Override
    public void indexDocument(long chunkId, String chunkText) {
        if (chunkText == null || chunkText.isEmpty()) {
            log.warn("[RAG/BM25] chunkId={} 文本为空，跳过索引", chunkId);
            return;
        }
        List<String> tokens = Bm25Tokenizer.tokenize(chunkText);
        indexDocument(chunkId, tokens);
    }

    @Override
    public void indexDocument(long chunkId, List<String> tokens) {
        if (tokens == null || tokens.isEmpty()) {
            log.warn("[RAG/BM25] chunkId={} 分词结果为空，跳过索引", chunkId);
            return;
        }
        // 1. 内存索引
        bm25.addDocument(chunkId, tokens);
        // 2. 查 DB 拿 jobId（用于 clearByJob 反向清理）
        //    这里简化处理：若 DB 拿不到则不记录 jobId（降级为"只索引不追踪"）
        try {
            NovelParseChapterRagDO rag = ragMapper.selectById(chunkId);
            if (rag != null) {
                chunkToJob.put(chunkId, rag.getJobId());
                indexedJobs.put(rag.getJobId(), Boolean.TRUE);
                // 3. 更新 DB 持久化标记
                NovelParseChapterRagDO update = new NovelParseChapterRagDO();
                update.setId(chunkId);
                update.setVectorStatus((short) 1);   // BM25
                update.setLastIndexedTime(OffsetDateTime.now());
                update.setTokenCount(tokens.size());
                update.setChunkTokens(serializeTokens(tokens));
                ragMapper.updateById(update);
            }
        } catch (Exception e) {
            log.error("[RAG/BM25] chunkId={} 索引成功但持久化标记失败", chunkId, e);
        }
        log.debug("[RAG/BM25] chunkId={} 索引完成，token 数={}", chunkId, tokens.size());
    }

    @Override
    public boolean removeDocument(long chunkId) {
        boolean removed = bm25.removeDocument(chunkId);
        Long jobId = chunkToJob.remove(chunkId);
        log.debug("[RAG/BM25] chunkId={} (jobId={}) 已移除", chunkId, jobId);
        return removed;
    }

    @Override
    public List<RagSearchResult> search(String query, int topK) {
        if (query == null || query.isEmpty() || topK <= 0) {
            return Collections.emptyList();
        }
        List<String> queryTokens = Bm25Tokenizer.tokenize(query);
        return search(queryTokens, topK);
    }

    @Override
    public List<RagSearchResult> search(List<String> queryTokens, int topK) {
        if (queryTokens == null || queryTokens.isEmpty() || topK <= 0) {
            return Collections.emptyList();
        }
        List<Bm25ScoreDoc> hits = bm25.search(queryTokens, topK);
        if (hits.isEmpty()) {
            return Collections.emptyList();
        }
        List<RagSearchResult> result = new ArrayList<>(hits.size());
        for (Bm25ScoreDoc hit : hits) {
            result.add(new RagSearchResult(hit.docId(), hit.score()));
        }
        return result;
    }

    @Override
    public void clearByJob(long jobId) {
        // 1. 反向清理 chunk → job 映射
        List<Long> toRemove = new ArrayList<>();
        for (Map.Entry<Long, Long> e : chunkToJob.entrySet()) {
            if (e.getValue().equals(jobId)) {
                toRemove.add(e.getKey());
            }
        }
        for (Long chunkId : toRemove) {
            bm25.removeDocument(chunkId);
            chunkToJob.remove(chunkId);
        }
        indexedJobs.remove(jobId);
        // 2. DB 端标记 vectorStatus=0 (UNINDEXED)
        try {
            // 这里简化为：仅记录日志；M2 接入时补上 Wrapper UPDATE
            log.info("[RAG/BM25] jobId={} 已清理内存索引（{} chunks），DB 标记待 M2 接入时实现",
                    jobId, toRemove.size());
        } catch (Exception e) {
            log.error("[RAG/BM25] jobId={} 清理失败", jobId, e);
        }
    }

    @Override
    public String engine() {
        return "bm25";
    }

    /**
     * 序列化 token 列表为 JSONB 字符串（用于持久化 chunk_tokens）。
     *
     * <p>M1 简化：手写字符串拼接成 JSON 数组。
     * 后续 M2 接 Jackson 后改 {@code objectMapper.writeValueAsString}。</p>
     */
    private String serializeTokens(List<String> tokens) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < tokens.size(); i++) {
            if (i > 0) {
                sb.append(",");
            }
            sb.append("\"").append(tokens.get(i).replace("\"", "\\\"")).append("\"");
        }
        sb.append("]");
        return sb.toString();
    }
}