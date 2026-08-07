package com.zzdzz.business.novel.service.parser;

/**
 * 小说解析 - 章纲生成阶段服务接口。
 *
 * <h2>职责</h2>
 * <p>阶段②：逐章调 LLM 生成章纲（200-400 字摘要 + key_events + pov_character + emotion_arc + foreshadow）。
 * 章纲写 {@code material(type=CHAPTER_OUTLINE)}，关联 {@code novel_parse_chapter.outline_id}。</p>
 *
 * <h2>RAG 上下文</h2>
 * <p>根据章节字数动态选上下文：≤8000 全文；8000-30000 RAG top-5；&gt;30000 RAG top-8 + 首 2000 + 尾 1000。</p>
 *
 * <h2>容错</h2>
 * <p>单章 LLM 调用指数退避 3 次（1s/2s/4s），3 次仍失败标 FAILED 继续下一章（partial success）。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public interface ChapterOutlineService {

    /**
     * 执行章纲生成阶段。
     *
     * @param jobId 解析任务 id
     * @return 执行结果
     */
    com.zzdzz.business.novel.service.parser.internal.StageExecutionResult execute(long jobId);
}