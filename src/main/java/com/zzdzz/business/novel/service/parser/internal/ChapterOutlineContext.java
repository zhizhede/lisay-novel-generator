package com.zzdzz.business.novel.service.parser.internal;

import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;

import java.util.List;

/**
 * 章纲生成上下文（M2.3）。
 *
 * <p>封装单章生成所需的所有上下文，供 prompt 构造与重试使用。</p>
 *
 * @param chapter         章节记录（含 chapterContent / chapterIndex / chapterTitle）
 * @param ragContext      RAG 召回的相关前文片段
 * @param charCount       章节正文字数（用于动态选上下文策略）
 * @param includeHeadTail 是否使用"首 N + 尾 N"策略（&gt; 30K 字章节）
 * @param headLines       章节头部行（前 2000 字）
 * @param tailLines       章节尾部行（后 1000 字）
 */
public record ChapterOutlineContext(
        NovelParseChapterDO chapter,
        List<String> ragContext,
        int charCount,
        boolean includeHeadTail,
        String headLines,
        String tailLines
) {
}