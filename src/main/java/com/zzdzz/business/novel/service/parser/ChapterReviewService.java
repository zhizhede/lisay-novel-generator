package com.zzdzz.business.novel.service.parser;

import com.zzdzz.business.novel.service.parser.internal.ChapterInstruction;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;

import java.util.List;

/**
 * 章节审核服务接口（M2.5）。
 *
 * <h2>职责</h2>
 * <p>阶段①与②之间的"REVIEW_WAITING"阶段处理：</p>
 * <ol>
 *   <li>接收用户在 30s 倒计时期间提交的指令（MERGE/SPLIT/RENAME/DELETE/APPROVE）</li>
 *   <li>应用指令到 {@code novel_parse_chapter} 表</li>
 *   <li>续期 / 取消 / 暂停倒计时</li>
 *   <li>用户确认后推进到下一阶段（{@code CHAPTER_OUTLINE}）</li>
 * </ol>
 *
 * <h2>API 设计</h2>
 * <ul>
 *   <li>{@link #startReview(long, int)} - 启动 30s 倒计时（切章完成后调）</li>
 *   <li>{@link #submitInstruction(long, ChapterInstruction)} - 提交指令，自动续期倒计时</li>
 *   <li>{@link #confirm(long)} - 用户确认，推进下一阶段</li>
 *   <li>{@link #cancel(long)} - 取消任务</li>
 * </ul>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public interface ChapterReviewService {

    /**
     * 启动倒计时。
     *
     * @param jobId          解析任务 id
     * @param timeoutSeconds 倒计时秒数（默认 30）
     * @return 倒计时截止时间（OffsetDateTime 字符串）
     */
    String startReview(long jobId, int timeoutSeconds);

    /**
     * 提交审核指令。
     *
     * <p>用户提交指令后，自动续期倒计时（剩余时间基础上 + 30s）。</p>
     *
     * @param jobId       解析任务 id
     * @param instruction 审核指令
     * @return 执行结果（成功 / 失败的描述）
     */
    String submitInstruction(long jobId, ChapterInstruction instruction);

    /**
     * 用户确认（审核通过），推进下一阶段。
     */
    StageExecutionResult confirm(long jobId);

    /**
     * 取消任务。
     */
    void cancel(long jobId);

    /**
     * 列出当前任务的章节列表（前端审核页面用）。
     */
    List<?> listChapters(long jobId);
}