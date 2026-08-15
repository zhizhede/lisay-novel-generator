package com.zzdzz.business.novel.service.parser.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.ChapterReviewService;
import com.zzdzz.business.novel.service.parser.internal.ChapterInstruction;
import com.zzdzz.business.novel.service.parser.internal.ChapterInstructionType;
import com.zzdzz.business.novel.service.parser.internal.NovelParseOrchestrator;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.ReviewDeadline;
import com.zzdzz.business.novel.service.parser.internal.ReviewDeadlineManager;
import com.zzdzz.business.novel.service.parser.internal.ReviewDeadlineManager.ReviewTimeoutHandler;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 章节审核服务默认实现（M2.5）。
 *
 * <h2>5 类指令应用</h2>
 * <ul>
 *   <li><b>APPROVE</b>：批量标记 chapter.review_status=1</li>
 *   <li><b>MERGE</b>：合并 chapterIds 为 1 章，更新首章 title + 拼接 content，删除其余</li>
 *   <li><b>SPLIT</b>：按 splitPoint 拆 chapterIds[0] 为两章</li>
 *   <li><b>RENAME</b>：更新 chapterIds[0].chapterTitle</li>
 *   <li><b>DELETE</b>：软删除 chapterIds（deleted=1）</li>
 * </ul>
 *
 * <h2>倒计时交互</h2>
 * <p>每次用户提交指令 → 续期 30s；用户点击"确认" → 立即推下一阶段；
 * 30s 到期无操作 → 自动推下一阶段。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DefaultChapterReviewService implements ChapterReviewService {

    private static final int DEFAULT_TIMEOUT_SECONDS = 30;

    private final NovelParseJobMapper jobMapper;
    private final NovelParseChapterMapper chapterMapper;
    private final ParseEventPublisher eventPublisher;
    private final ReviewDeadlineManager deadlineManager;
    private final NovelParseOrchestrator orchestrator;

    @Override
    public String startReview(long jobId, int timeoutSeconds) {
        // 启动倒计时 + 推送 REVIEW_WAIT 事件
        int timeout = timeoutSeconds <= 0 ? DEFAULT_TIMEOUT_SECONDS : timeoutSeconds;
        ReviewDeadline rd = deadlineManager.startReview(jobId, timeout, this::onReviewTimeout);
        eventPublisher.publishReviewWait(jobId, rd.getDeadline(), null);
        // 推进 job stage 到 REVIEW_WAITING
        updateJobStage(jobId, ParseStage.REVIEW_WAITING);
        return rd.getDeadline().toString();
    }

    @Override
    public String submitInstruction(long jobId, ChapterInstruction instruction) {
        if (instruction == null || instruction.getType() == null) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "指令类型不能为空");
        }
        log.info("[Review] jobId={} 提交指令: type={} chapterIds={} newTitle={}",
                jobId, instruction.getType(), instruction.getChapterIds(), instruction.getNewTitle());

        String result;
        try {
            result = applyInstruction(jobId, instruction);
        } catch (Exception e) {
            log.error("[Review] jobId={} 指令应用失败: {}", jobId, e.getMessage(), e);
            throw new RuntimeException("指令应用失败: " + e.getMessage(), e);
        }

        // 续期倒计时（剩余 30s）
        deadlineManager.startReview(jobId, DEFAULT_TIMEOUT_SECONDS, this::onReviewTimeout);
        // 推送 REVIEW_ACTION 事件
        eventPublisher.publishReviewAction(jobId,
                instruction.getType().name(), null);
        return result;
    }

    /**
     * 应用指令（事务包裹）。
     */
    @Transactional
    String applyInstruction(long jobId, ChapterInstruction instruction) {
        ChapterInstructionType type = instruction.getType();
        List<Long> chapterIds = instruction.getChapterIds() == null ? List.of() : instruction.getChapterIds();

        switch (type) {
            case APPROVE:
                return applyApprove(jobId, chapterIds);
            case MERGE:
                return applyMerge(jobId, chapterIds, instruction.getNewTitle());
            case SPLIT:
                return applySplit(jobId, chapterIds, instruction.getSplitPoint(), instruction.getNewTitle());
            case RENAME:
                return applyRename(jobId, chapterIds, instruction.getNewTitle());
            case DELETE:
                return applyDelete(jobId, chapterIds);
            default:
                throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "未知指令类型: " + type);
        }
    }

    /**
     * APPROVE：批量标记 chapter.review_status=1（审核通过）。
     */
    String applyApprove(long jobId, List<Long> chapterIds) {
        com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<NovelParseChapterDO> wrapper =
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<NovelParseChapterDO>()
                        .eq("job_id", jobId)
                        .eq("deleted", 0)
                        .set("review_status", 1)
                        .set("review_time", OffsetDateTime.now())
                        .set("review_action", "APPROVE");
        if (!chapterIds.isEmpty()) {
            wrapper.in("id", chapterIds);
        }
        chapterMapper.update(null, wrapper);
        return chapterIds.isEmpty()
                ? "已审核通过所有章节"
                : "已审核通过 " + chapterIds.size() + " 章";
    }

    /**
     * MERGE：合并 chapterIds 为 1 章。
     */
    String applyMerge(long jobId, List<Long> chapterIds, String newTitle) {
        if (chapterIds.size() < 2) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID,
                "MERGE 至少需要 2 个章节，当前: " + chapterIds.size());
        }
        List<NovelParseChapterDO> chapters = new ArrayList<>(chapterMapper.selectBatchIds(chapterIds));
        if (chapters.size() != chapterIds.size()) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "部分章节不存在: " + chapterIds);
        }
        // 按 chapterIndex 排序
        chapters.sort((a, b) -> {
            Integer ai = a.getChapterIndex();
            Integer bi = b.getChapterIndex();
            if (ai == null) ai = 0;
            if (bi == null) bi = 0;
            return Integer.compare(ai, bi);
        });

        NovelParseChapterDO first = chapters.get(0);
        // 拼接 content
        StringBuilder mergedContent = new StringBuilder();
        int mergedCharCount = 0;
        for (int i = 0; i < chapters.size(); i++) {
            if (i > 0) mergedContent.append("\n\n");
            String content = chapters.get(i).getChapterContent();
            if (content != null) {
                mergedContent.append(content);
                mergedCharCount += content.length();
            }
        }

        // 更新首章
        NovelParseChapterDO updateFirst = new NovelParseChapterDO();
        updateFirst.setId(first.getId());
        updateFirst.setChapterTitle(newTitle != null && !newTitle.isBlank() ? newTitle : first.getChapterTitle());
        updateFirst.setChapterContent(mergedContent.toString());
        updateFirst.setCharCount(mergedCharCount);
        updateFirst.setUserModified((short) 1);
        updateFirst.setReviewStatus((short) 2);   // 已修改
        updateFirst.setReviewTime(OffsetDateTime.now());
        updateFirst.setReviewAction("MERGE");
        chapterMapper.updateById(updateFirst);

        // 软删除其他章节（用 LambdaUpdateWrapper 直接 SQL，避免 setDeleted 不存在）
        List<Long> idsToDelete = new ArrayList<>();
        for (int i = 1; i < chapters.size(); i++) {
            idsToDelete.add(chapters.get(i).getId());
        }
        if (!idsToDelete.isEmpty()) {
            chapterMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<NovelParseChapterDO>()
                    .in("id", idsToDelete)
                    .set("deleted", 1)
                    .set("review_status", 2)
                    .set("review_time", OffsetDateTime.now())
                    .set("review_action", "MERGE")
            );
        }

        return "合并 " + chapterIds.size() + " 章为 1 章，新标题: " + updateFirst.getChapterTitle();
    }

    /**
     * SPLIT：按 splitPoint 拆 chapterIds[0] 为两章。
     */
    String applySplit(long jobId, List<Long> chapterIds, String splitPoint, String newTitle) {
        if (chapterIds.size() != 1) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "SPLIT 只能对 1 个章节操作，当前: " + chapterIds.size());
        }
        if (splitPoint == null || splitPoint.isBlank()) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "SPLIT 必须指定 splitPoint");
        }
        NovelParseChapterDO chapter = chapterMapper.selectById(chapterIds.get(0));
        if (chapter == null) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "章节不存在: " + chapterIds.get(0));
        }
        String content = chapter.getChapterContent();
        int idx = content.indexOf(splitPoint);
        if (idx < 0) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "splitPoint 在章节正文中未找到: " + splitPoint);
        }
        String firstHalf = content.substring(0, idx);
        String secondHalf = content.substring(idx);

        // 更新原章节为前半段
        NovelParseChapterDO updateFirst = new NovelParseChapterDO();
        updateFirst.setId(chapter.getId());
        updateFirst.setChapterContent(firstHalf);
        updateFirst.setCharCount(firstHalf.length());
        updateFirst.setUserModified((short) 1);
        updateFirst.setReviewStatus((short) 2);
        updateFirst.setReviewTime(OffsetDateTime.now());
        updateFirst.setReviewAction("SPLIT");
        chapterMapper.updateById(updateFirst);

        // 创建后半段新章节
        NovelParseChapterDO newChapter = new NovelParseChapterDO();
        newChapter.setJobId(jobId);
        newChapter.setChapterIndex(chapter.getChapterIndex() + 1);   // 插在原章节后面
        newChapter.setChapterTitle(newTitle != null && !newTitle.isBlank()
                ? newTitle
                : chapter.getChapterTitle() + " (续)");
        newChapter.setChapterContent(secondHalf);
        newChapter.setCharCount(secondHalf.length());
        newChapter.setUserModified((short) 1);
        newChapter.setReviewStatus((short) 2);
        newChapter.setReviewAction("SPLIT");
        chapterMapper.insert(newChapter);

        // 把后续章节的 chapterIndex 都 +1
        shiftChapterIndexes(jobId, chapter.getChapterIndex() + 1, 1);

        return "已从 '" + splitPoint + "' 拆分，新章节: " + newChapter.getChapterTitle();
    }

    /**
     * RENAME：更新 chapterTitle。
     */
    String applyRename(long jobId, List<Long> chapterIds, String newTitle) {
        if (chapterIds.size() != 1) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "RENAME 只能对 1 个章节操作");
        }
        if (newTitle == null || newTitle.isBlank()) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "RENAME 必须指定 newTitle");
        }
        NovelParseChapterDO update = new NovelParseChapterDO();
        update.setId(chapterIds.get(0));
        update.setChapterTitle(newTitle);
        update.setUserModified((short) 1);
        update.setReviewStatus((short) 2);
        update.setReviewTime(OffsetDateTime.now());
        update.setReviewAction("RENAME");
        chapterMapper.updateById(update);
        return "已重命名为: " + newTitle;
    }

    /**
     * DELETE：软删除章节。
     */
    String applyDelete(long jobId, List<Long> chapterIds) {
        if (chapterIds.isEmpty()) {
            throw new com.zzdzz.common.exception.BizException(
                com.zzdzz.common.result.ResultCode.NOVEL_REVIEW_INSTRUCTION_INVALID, "DELETE 至少需要 1 个章节");
        }
        chapterMapper.update(null, new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<NovelParseChapterDO>()
                .eq("job_id", jobId)
                .in("id", chapterIds)
                .eq("deleted", 0)
                .set("deleted", 1)
                .set("review_status", 2)
                .set("review_time", OffsetDateTime.now())
                .set("review_action", "DELETE")
        );
        return "已删除 " + chapterIds.size() + " 章";
    }

    /**
     * 把 [fromIndex, +∞) 范围内的章节 chapterIndex 都 +offset。
     */
    void shiftChapterIndexes(long jobId, int fromIndex, int offset) {
        List<NovelParseChapterDO> laterChapters = chapterMapper.selectList(
                new LambdaQueryWrapper<NovelParseChapterDO>()
                        .eq(NovelParseChapterDO::getJobId, jobId)
                        .ge(NovelParseChapterDO::getChapterIndex, fromIndex)
                        .eq(NovelParseChapterDO::getDeleted, 0)
                        .orderByAsc(NovelParseChapterDO::getChapterIndex)
        );
        for (NovelParseChapterDO ch : laterChapters) {
            NovelParseChapterDO update = new NovelParseChapterDO();
            update.setId(ch.getId());
            update.setChapterIndex(ch.getChapterIndex() + offset);
            chapterMapper.updateById(update);
        }
    }

    /**
     * 倒计时到期回调。
     */
    void onReviewTimeout(long jobId) {
        log.info("[Review] jobId={} 倒计时到期，自动推下一阶段", jobId);
        updateJobStage(jobId, ParseStage.CHAPTER_OUTLINE);
        // 异步推下一阶段
        orchestrator.runPipeline(jobId);
    }

    @Override
    public StageExecutionResult confirm(long jobId) {
        log.info("[Review] jobId={} 用户确认，推下一阶段", jobId);
        deadlineManager.cancelReview(jobId);
        updateJobStage(jobId, ParseStage.CHAPTER_OUTLINE);
        // 异步推下一阶段
        orchestrator.runPipeline(jobId);
        return StageExecutionResult.success();
    }

    @Override
    public void cancel(long jobId) {
        log.info("[Review] jobId={} 取消任务", jobId);
        deadlineManager.cancelReview(jobId);
    }

    @Override
    public List<?> listChapters(long jobId) {
        return new ArrayList<>(chapterMapper.selectList(
                new LambdaQueryWrapper<NovelParseChapterDO>()
                        .eq(NovelParseChapterDO::getJobId, jobId)
                        .eq(NovelParseChapterDO::getDeleted, 0)
                        .orderByAsc(NovelParseChapterDO::getChapterIndex)
        ));
    }

    /**
     * 更新 job 的 stage。
     */
    void updateJobStage(long jobId, ParseStage stage) {
        com.zzdzz.business.novel.persistence.entity.NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) return;
        job.setStage(stage.name());
        job.setCurrentStage(stage.name());
        jobMapper.updateById(job);
    }
}