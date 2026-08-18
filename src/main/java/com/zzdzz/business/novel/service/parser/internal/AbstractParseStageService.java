package com.zzdzz.business.novel.service.parser.internal;

import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 小说解析 - 阶段服务模板方法基类。
 *
 * <h2>设计动机</h2>
 * <p>4 个 StageService（切章 / 章纲 / 人物 / 全书大纲）的状态机推进逻辑大量重复：
 * "阶段开始 → 推进 stage / status → 执行 doExecute → 阶段完成或失败"。
 * 参考已有 {@code AbstractGenerationService} 模板方法模式，把公共部分抽到基类。</p>
 *
 * <h2>3 个抽象方法</h2>
 * <ul>
 *   <li>{@link #currentStage()} - 当前阶段枚举</li>
 *   <li>{@link #doExecute(NovelParseJobDO)} - 阶段业务逻辑（子类实现）</li>
 *   <li>{@link #nextStageOnSuccess()} - 成功后流转到的下一阶段</li>
 * </ul>
 *
 * <h2>状态机</h2>
 * <pre>
 *   ┌─── execute(jobId) ───┐
 *   │                       ▼
 *   │  ① 加载 job，校验 stage == currentStage（防乱序）
 *   │                       │
 *   │  ② 推进 stage / status / progress，发布 STAGE_START
 *   │                       │
 *   │  ③ doExecute(job) [事务由子类决定]
 *   │     ├── 成功 → 推进到 nextStageOnSuccess()，发布 STAGE_DONE
 *   │     └── 失败 → 写 errorCode / errorMessage / stage=FAILED，发布 ERROR
 *   └──────────────────────────────────────────────────────
 * </pre>
 *
 * <h2>事务粒度</h2>
 * <p>doExecute 子类负责事务边界（{@code @Transactional}），基类不强制事务
 * （避免长时间 LLM 调用占用数据库连接）。</p>
 *
 * <h2>self-invocation 修复（2026-08-08）</h2>
 * <p>早期版本基类的 {@code execute()} / {@code onStageSuccess()} 等模板方法
 * 通过 {@code this.xxx()} 调用 {@code @Transactional(REQUIRES_NEW)} 注解的
 * {@code updateJobStage()} / {@code updateJobFailure()}，属 self-invocation，
 * Spring AOP 代理不生效，导致 job 状态从未被回写到 DB，流水线永远卡在 PENDING。</p>
 *
 * <p>修复方案：把 job 状态更新抽到独立 bean {@link NovelParseJobUpdater}，
 * 通过字段注入走 bean 调用，跨 bean 即走 Spring 代理，{@code @Transactional} 生效。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@RequiredArgsConstructor
public abstract class AbstractParseStageService {

    protected final NovelParseJobMapper jobMapper;
    protected final ParseEventPublisher eventPublisher;
    /**
     * 独立 updater bean：跨 bean 调用走 Spring 代理，{@code @Transactional(REQUIRES_NEW)} 生效。
     */
    protected final NovelParseJobUpdater jobUpdater;

    /** config JSON 中用户指定解析模型的键，如 {"llmModelId":123} */
    private static final Pattern LLM_MODEL_ID_PATTERN = Pattern.compile("\"llmModelId\"\\s*:\\s*(\\d+)");

    /**
     * 从 job.config 读取用户指定的解析模型 id。
     *
     * <p>config 由 {@code DefaultNovelParseJobService.saveToTempFile} 写入，
     * 形如 {@code {"llmModelId":123}}；未指定 / job 为 null / 解析失败时返回 null，
     * 各阶段 SkillRequest 携带 null → SkillEngine 回退默认模型。</p>
     *
     * @param job 解析任务 DO（可为 null）
     * @return 用户指定模型 id，无则 null
     */
    protected Long resolveLlmModelId(NovelParseJobDO job) {
        if (job == null || job.getConfig() == null || job.getConfig().isBlank()) {
            return null;
        }
        try {
            Matcher m = LLM_MODEL_ID_PATTERN.matcher(job.getConfig());
            return m.find() ? Long.valueOf(m.group(1)) : null;
        } catch (Exception e) {
            log.warn("[Parse] jobId={} 解析 config.llmModelId 失败，回退默认模型: {}",
                    job.getId(), job.getConfig(), e);
            return null;
        }
    }

    /**
     * 解析任务的创建者 userId。
     *
     * <p>模型路由 {@code ModelRouter.resolveById(modelId, userId)} 的三层校验
     * （GLOBAL ∪ 本人私有）需要该 userId；job 为 null 时返回 null。</p>
     *
     * @param job 解析任务 DO（可为 null）
     * @return 创建者 userId，无则 null
     */
    protected Long creatorUserId(NovelParseJobDO job) {
        return job == null ? null : job.getCreatedBy();
    }

    /**
     * 当前阶段枚举。
     */
    protected abstract ParseStage currentStage();

    /**
     * 阶段业务逻辑（子类实现）。
     *
     * <p>注：声明为 {@code public}（非 {@code protected}）便于单元测试直接调用，
     * 无需 mock {@code jobMapper.selectById}。</p>
     *
     * @param job 解析任务 DO（已加载）
     * @return 阶段执行结果（success=true 才推进下一阶段）
     */
    public abstract StageExecutionResult doExecute(NovelParseJobDO job);

    /**
     * 成功后流转到的下一阶段。
     */
    protected abstract ParseStage nextStageOnSuccess();

    /**
     * 模板方法：执行一个阶段。
     *
     * @param jobId 解析任务 id
     * @return 阶段执行结果
     */
    public StageExecutionResult execute(long jobId) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) {
            throw new IllegalArgumentException("Parse job not found: " + jobId);
        }
        log.info("[Parse/{}] 开始执行 jobId={}", currentStage(), jobId);

        // ① 发布 STAGE_START
        eventPublisher.publishStageStart(
                jobId,
                currentStage(),
                0,    // total 子类可通过 eventPublisher 单独推送 STAGE_PROGRESS
                "阶段开始：" + currentStage().name()
        );

        StageExecutionResult result;
        try {
            // ② 推进 job 状态（running + currentStage）—— 走 bean 调用
            jobUpdater.updateStage(jobId, currentStage(), ParseStatus.RUNNING, null);

            // ③ 子类业务逻辑
            result = doExecute(job);

            // ④ 处理结果
            if (result.isSuccess()) {
                onStageSuccess(jobId, result);
            } else {
                onStageFailure(jobId, result);
            }
        } catch (Exception e) {
            log.error("[Parse/{}] jobId={} 执行异常", currentStage(), jobId, e);
            onStageException(jobId, e);
            return StageExecutionResult.failure("NOVEL_PARSE_STAGE_EXCEPTION", e.getMessage());
        }
        return result;
    }

    /**
     * 推进到下一阶段 + 发布 STAGE_PROGRESS(完成)。
     *
     * <p>注意：本方法在 {@code execute()} 内通过 {@code this} 调用，但更新 DB 的
     * {@link NovelParseJobUpdater#updateStage} 是独立 bean，跨 bean 走代理。</p>
     */
    protected void onStageSuccess(long jobId, StageExecutionResult result) {
        jobUpdater.updateStage(jobId, nextStageOnSuccess(), ParseStatus.RUNNING, null);
        eventPublisher.publishStageProgress(
                jobId,
                nextStageOnSuccess(),
                100, 100,
                "阶段完成：" + currentStage().name()
        );
        log.info("[Parse/{}] jobId={} 阶段成功 → {}", currentStage(), jobId, nextStageOnSuccess());
    }

    /**
     * 阶段失败：写 errorCode/errorMessage/stage=FAILED + 发布 ERROR。
     */
    protected void onStageFailure(long jobId, StageExecutionResult result) {
        jobUpdater.updateFailure(jobId, result.getErrorCode(), result.getErrorMessage());
        eventPublisher.publishError(
                jobId,
                currentStage(),
                result.getErrorCode(),
                result.getErrorMessage()
        );
        log.warn("[Parse/{}] jobId={} 阶段失败：{} - {}",
                currentStage(), jobId, result.getErrorCode(), result.getErrorMessage());
    }

    /**
     * 阶段异常：包装为 FAILED。
     */
    protected void onStageException(long jobId, Exception e) {
        jobUpdater.updateFailure(jobId, "NOVEL_PARSE_STAGE_EXCEPTION", e.getMessage());
        eventPublisher.publishError(
                jobId,
                currentStage(),
                "NOVEL_PARSE_STAGE_EXCEPTION",
                e.getMessage()
        );
    }

    // ---------------------------------------------------------------------
    // 兼容方法：保留旧版 protected 方法签名（无 self-invocation 时仍可用），
    // 推荐外部统一改用 NovelParseJobUpdater。
    // ---------------------------------------------------------------------

    /**
     * @deprecated self-invocation 会让 {@code @Transactional(REQUIRES_NEW)} 失效，
     *             请用 {@link NovelParseJobUpdater#updateStage} 替代。
     */
    @Deprecated
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    protected void updateJobStage(long jobId, ParseStage stage, ParseStatus status, String errorMessage) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) return;
        job.setStage(stage.name());
        job.setStatus(status.code());
        job.setCurrentStage(stage.name());
        job.setErrorMessage(errorMessage);
        if (stage == ParseStage.COMPLETED) {
            job.setEndTime(OffsetDateTime.now());
            job.setProgress((short) 100);
        }
        jobMapper.updateById(job);
    }

    /**
     * @deprecated self-invocation 会让 {@code @Transactional(REQUIRES_NEW)} 失效，
     *             请用 {@link NovelParseJobUpdater#updateFailure} 替代。
     */
    @Deprecated
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    protected void updateJobFailure(long jobId, String errorCode, String errorMessage) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) return;
        job.setStage(ParseStage.FAILED.name());
        job.setStatus(ParseStatus.FAILED.code());
        job.setCurrentStage(ParseStage.FAILED.name());
        job.setErrorCode(errorCode);
        job.setErrorMessage(errorMessage);
        job.setEndTime(OffsetDateTime.now());
        jobMapper.updateById(job);
    }
}
