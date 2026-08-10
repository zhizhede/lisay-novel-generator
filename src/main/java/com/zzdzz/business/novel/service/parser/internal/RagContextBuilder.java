package com.zzdzz.business.novel.service.parser.internal;

import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.service.parser.rag.RagSearchResult;
import com.zzdzz.business.novel.service.parser.rag.RagService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * RAG 上下文构造器（M2.3 设计文档 §5.3）。
 *
 * <h2>按字数动态选策略</h2>
 * <pre>
 *   ≤ 8000 字   → 全文纳入 prompt（无需 RAG）
 *   8000-30000 字 → RAG top-5（按 LLM prompt 关键词检索前文）
 *   &gt; 30000 字  → RAG top-8 + 首 2000 字 + 尾 1000 字
 * </pre>
 *
 * <h2>为什么需要 RAG</h2>
 * <p>LLM 上下文窗口有限（如 GPT-4 8K / Claude 100K），对于超长单章（&gt;30K 字）
 * 无法全量输入。RAG 通过检索前文关键片段，让 LLM 理解上下文。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RagContextBuilder {

    /** 短篇阈值（≤8000 字走全文） */
    public static final int SHORT_THRESHOLD = 8_000;

    /** 中篇阈值（8000-30000 走 RAG top-5） */
    public static final int MEDIUM_THRESHOLD = 30_000;

    /** 长篇 RAG top-K */
    public static final int MEDIUM_TOP_K = 5;

    /** 超长篇 RAG top-K */
    public static final int LONG_TOP_K = 8;

    /** 超长篇头部字符数 */
    public static final int HEAD_CHARS = 2_000;

    /** 超长篇尾部字符数 */
    public static final int TAIL_CHARS = 1_000;

    private final RagService ragService;

    /**
     * 构造章纲上下文。
     *
     * @param chapter 章节记录
     * @return 上下文（含 RAG 片段 + 是否含首尾）
     */
    public ChapterOutlineContext build(NovelParseChapterDO chapter) {
        String content = chapter.getChapterContent();
        int charCount = content == null ? 0 : content.length();

        if (charCount <= SHORT_THRESHOLD) {
            // 短篇：全文已通过 DefaultChapterOutlineService.invokeSkillOnce() 的
            // userInput(chapterContent) 传入 SkillRequest，无需再塞到 headLines 变量
            // （headLines 走 TemplateRenderer 校验 MAX_VAR_VALUE_CHARS=2000）。
            return new ChapterOutlineContext(chapter, List.of(),
                    charCount, false, null, null);
        }

        if (charCount <= MEDIUM_THRESHOLD) {
            // 中篇：RAG top-5
            List<String> ragContext = retrieveContext(content, MEDIUM_TOP_K);
            return new ChapterOutlineContext(chapter, ragContext,
                    charCount, false, null, null);
        }

        // 超长篇：RAG top-8 + 首 2000 + 尾 1000
        List<String> ragContext = retrieveContext(content, LONG_TOP_K);
        String head = content.substring(0, Math.min(HEAD_CHARS, charCount));
        String tail = content.substring(Math.max(0, charCount - TAIL_CHARS));
        log.debug("[RAG] 超长章节: id={} charCount={} ragSize={}", chapter.getId(), charCount, ragContext.size());
        return new ChapterOutlineContext(chapter, ragContext,
                charCount, true, head, tail);
    }

    /**
     * 按章节正文前 200 字提取检索 query（避免空 query / 整章 query 太长）。
     */
    private List<String> retrieveContext(String content, int topK) {
        if (content == null || content.isEmpty()) {
            return List.of();
        }
        String query = content.length() > 200 ? content.substring(0, 200) : content;
        List<RagSearchResult> hits = ragService.search(query, topK);
        if (hits.isEmpty()) {
            return List.of();
        }
        List<String> result = new ArrayList<>(hits.size());
        for (RagSearchResult hit : hits) {
            // RagService.search 只返回 chunkId，文本需要业务层按 chunkId 查 DB
            // M2.3 简化：仅返回 chunkId 字符串占位，M2.5 接 material 关联后查文本
            result.add("[chunkId=" + hit.chunkId() + " score=" + String.format("%.3f", hit.score()) + "]");
        }
        return result;
    }
}