package com.zzdzz.business.novel.service.parser.rag.bm25;

/**
 * BM25 检索得分文档。
 *
 * @param docId  文档 ID（对应 {@code novel_parse_chapter_rag.id}）
 * @param score  BM25 相关性得分（越高越相关）
 */
public record Bm25ScoreDoc(long docId, double score) {
}