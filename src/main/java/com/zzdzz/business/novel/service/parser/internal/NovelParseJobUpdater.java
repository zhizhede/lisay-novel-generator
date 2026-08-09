package com.zzdzz.business.novel.service.parser.internal;

import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.ParseStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

/**
 * 独立 bean：把 {@code AbstractParseStageService} 内的 job 状态更新抽出来，
 * 解决 self-invocation 导致 {@code @Transactional(REQUIRES_NEW)} 失效的问题。
 *
 * <p>被父类通过依赖注入调用，跨 bean 走 Spring 代理，事务注解生效。
 *
 * <p>对应教训：Day 1 真教训——"注解 @X 自动起作用"前先确认拦截器/代理生效；
 * self-invocation 让 {@code @Transactional} / {@code @Async} 完全失效。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NovelParseJobUpdater {

    private final NovelParseJobMapper jobMapper;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateStage(long jobId, ParseStage stage, ParseStatus status, String errorMessage) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) {
            log.warn("[ParseJobUpdater] updateStage: jobId={} 不存在", jobId);
            return;
        }
        job.setStage(stage.name());
        job.setCurrentStage(stage.name());
        job.setStatus(status.code());
        if (errorMessage != null) {
            job.setErrorMessage(errorMessage);
        }
        int rows = jobMapper.updateById(job);
        log.info("[ParseJobUpdater] updateStage: jobId={} stage={} status={} rows={}",
                jobId, stage, status, rows);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateTotals(long jobId, int totalChapters, int totalCharacters, long fileSize) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) {
            log.warn("[ParseJobUpdater] updateTotals: jobId={} 不存在", jobId);
            return;
        }
        job.setTotalChapters(totalChapters);
        job.setTotalCharacters(totalCharacters);
        job.setFileSize(fileSize);
        int rows = jobMapper.updateById(job);
        log.info("[ParseJobUpdater] updateTotals: jobId={} chapters={} chars={} bytes={} rows={}",
                jobId, totalChapters, totalCharacters, fileSize, rows);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateFailure(long jobId, String errorCode, String errorMessage) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) {
            log.warn("[ParseJobUpdater] updateFailure: jobId={} 不存在", jobId);
            return;
        }
        job.setStage(ParseStage.FAILED.name());
        job.setCurrentStage(ParseStage.FAILED.name());
        job.setStatus(ParseStatus.FAILED.code());
        job.setErrorCode(errorCode);
        job.setErrorMessage(errorMessage);
        job.setEndTime(OffsetDateTime.now());
        int rows = jobMapper.updateById(job);
        log.warn("[ParseJobUpdater] updateFailure: jobId={} errCode={} rows={}",
                jobId, errorCode, rows);
    }
}
