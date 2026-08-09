package com.zzdzz.business.novel.service.parser.internal;

import com.zzdzz.business.novel.service.parser.BookOutlineService;
import com.zzdzz.business.novel.service.parser.ChapterOutlineService;
import com.zzdzz.business.novel.service.parser.ChapterSplitService;
import com.zzdzz.business.novel.service.parser.CharacterExtractService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 小说解析 - 异步协调器。
 *
 * <h2>职责</h2>
 * <p>协调 4 阶段流水线（切章 → 章纲 → 人物 → 全书大纲）的异步执行。
 * 4 阶段串行执行（章纲依赖切章结果，人物依赖章纲，全书大纲依赖前两者）；
 * 阶段内并发（章纲逐章 LLM 调用可并发）。</p>
 *
 * <h2>异步隔离</h2>
 * <p>{@link Async} 让 4 阶段在独立线程池执行，避免阻塞 Controller 线程；
 * 单阶段失败 → 整个任务 FAILED + 发布 ERROR 事件。</p>
 *
 * <h2>断点续传</h2>
 * <p>启动时检查 {@code novel_parse_job.currentStage}：
 * <ul>
 *   <li>PENDING / UPLOADED → 从切章开始</li>
 *   <li>CHAPTER_SPLIT → 从切章开始（可能切章完成后崩溃）</li>
 *   <li>CHAPTER_OUTLINE → 跳过切章，从未完成章节开始</li>
 *   <li>...</li>
 * </ul>
 * </p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NovelParseOrchestrator {

    private final ChapterSplitService chapterSplitService;
    private final ChapterOutlineService chapterOutlineService;
    private final CharacterExtractService characterExtractService;
    private final BookOutlineService bookOutlineService;
    private final NovelParseJobUpdater jobUpdater;

    /**
     * 异步执行 4 阶段流水线。
     *
     * @param jobId 解析任务 id
     */
    @Async("novelParseExecutor")
    public void runPipeline(long jobId) {
        log.info("[Parse/Pipeline] jobId={} 开始执行 4 阶段流水线, thread={}",
                jobId, Thread.currentThread().getName());

        try {
            // 阶段①：切章
            StageExecutionResult r1 = chapterSplitService.execute(jobId);
            if (!r1.isSuccess()) {
                log.warn("[Parse/Pipeline] jobId={} 阶段①切章失败，流水线终止, reason={}", jobId, r1.getErrorMessage());
                return;
            }

            // 阶段②：章纲
            StageExecutionResult r2 = chapterOutlineService.execute(jobId);
            if (!r2.isSuccess()) {
                log.warn("[Parse/Pipeline] jobId={} 阶段②章纲失败，流水线终止, reason={}", jobId, r2.getErrorMessage());
                return;
            }

            // 阶段③：人物
            StageExecutionResult r3 = characterExtractService.execute(jobId);
            if (!r3.isSuccess()) {
                log.warn("[Parse/Pipeline] jobId={} 阶段③人物失败，流水线终止, reason={}", jobId, r3.getErrorMessage());
                return;
            }

            // 阶段④：全书大纲
            StageExecutionResult r4 = bookOutlineService.execute(jobId);
            if (!r4.isSuccess()) {
                log.warn("[Parse/Pipeline] jobId={} 阶段④全书大纲失败，流水线终止, reason={}", jobId, r4.getErrorMessage());
                return;
            }

            log.info("[Parse/Pipeline] jobId={} 全部 4 阶段完成", jobId);
        } catch (Exception e) {
            // 关键（2026-08-09）：@Async 线程内任何异常必须捕获并标记 FAILED，
            // 否则任务永远 PENDING，前端 SSE 也看不到错误事件。
            log.error("[Parse/Pipeline] jobId={} 流水线异常中断", jobId, e);
            try {
                jobUpdater.updateFailure(jobId, "NOVEL_PARSE_PIPELINE_EXCEPTION",
                        "Pipeline 异常: " + e.getMessage());
            } catch (Exception nested) {
                log.error("[Parse/Pipeline] jobId={} 标记 FAILED 也失败", jobId, nested);
            }
        }
    }
}