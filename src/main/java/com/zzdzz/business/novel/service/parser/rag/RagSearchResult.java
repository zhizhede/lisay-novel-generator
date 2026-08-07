package com.zzdzz.business.novel.service.parser.rag;

/**
 * RAG 检索结果。
 *
 * <p>门面层只返回最小必要信息（chunkId + 得分），命中后的 {@code chunkText} /
 * {@code chapterId} 由业务层按 chunkId 自行回查，避免在检索结果里搬运大文本。
 *
 * @param chunkId 命中分片的 ID（对应 {@code novel_parse_chapter_rag.id}）
 * @param score   相关性得分（语义随实现而变：BM25 为 BM25 得分，向量为余弦相似度）
 */
public record RagSearchResult(long chunkId, double score) {
}