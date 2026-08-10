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

    /**
     * 重试单个失败章节的章纲生成（{@code outline_status=3}）。
     *
     * <p>由前端 "以章节为单位重试" 按钮触发。
     * 仅当 {@code outlineStatus != 2}（即 0 待处理 / 3 失败）时可重试，
     * 已成功的章节（{@code outlineStatus=2}）一律跳过。</p>
     *
     * <p>实现要求：
     * <ul>
     *   <li>校验章节存在且 {@code chapter.jobId == jobId}，否则抛 {@link IllegalArgumentException}</li>
     *   <li>方法本身必须 {@code @Async} 异步执行（不能阻塞 HTTP 响应）</li>
     *   <li>异步任务内异常必须捕获并写 {@code outline_error}，不能向上抛出</li>
     *   <li>成功 / 失败必须通过 {@code ParseEventPublisher} 推 SSE，
     *       事件类型 {@code chapter_retry}（payload 字段：chapterId / status / message）</li>
     * </ul>
     *
     * @param jobId 解析任务 id
     * @param chapterId 章节 id
     */
    void retryChapterOutline(long jobId, long chapterId);
}