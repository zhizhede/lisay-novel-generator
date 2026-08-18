package com.zzdzz.business.novel.service.parser.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.service.parser.ChapterOutlineService;
import com.zzdzz.business.novel.service.parser.internal.AbstractParseStageService;
import com.zzdzz.business.novel.service.parser.internal.BackoffRetry;
import com.zzdzz.business.novel.service.parser.internal.ChapterOutlineContext;
import com.zzdzz.business.novel.service.parser.internal.NovelParseJobUpdater;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.RagContextBuilder;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 默认章纲生成服务（M2.3）。
 *
 * <h2>职责</h2>
 * <p>阶段②：逐章调 LLM 生成章纲 → 写 {@code material(type=CHAPTER_OUTLINE)} → 关联 {@code chapter.outline_id}。</p>
 *
 * <h2>核心流程</h2>
 * <pre>
 *   ① 加载待处理章节（outline_status IN (0,3) → 待生成 / 失败重试）
 *   ② 对每章：
 *      a. RagContextBuilder.build() — 按字数动态选上下文策略
 *      b. SkillEngine.invoke(novel.parse.chapter-outline.v1, ctx) — LLM 调用
 *      c. 失败时 BackoffRetry 重试 3 次（1s/2s/4s + ±20% 抖动）
 *      d. 成功 → materialMapper.insert() → 回填 outline_id → outline_status=2
 *      e. 3 次仍失败 → outline_status=3 + outline_error，partial success 继续下一章
 *   ③ 进度推送（STAGE_PROGRESS / CHAPTER_DONE）
 * </pre>
 *
 * <h2>Partial Success</h2>
 * <p>部分章节失败不算任务失败，整体任务进入下一阶段（{@link ParseStage#CHARACTER_EXTRACT}），
 * 失败的章节在用户后续手工触发"重试该章节"时再处理（M2.5）。</p>
 *
 * <h2>Skill 注册</h2>
 * <p>{@link #SKILL_CODE}（{@code novel.parse.chapter-outline.v1}）的注册留给 M2.5 统一处理，
 * M2.3 测试用 mock {@link SkillEngine} 避免数据库依赖。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Service
public class DefaultChapterOutlineService extends AbstractParseStageService
        implements ChapterOutlineService {

    /** 解析专用章纲 skill code（M2.5 注册到 {@code ai_skill_definition}） */
    public static final String SKILL_CODE = "novel.parse.chapter-outline.v1";

    /** material.type 枚举值（与 DDL init-200 source_type 对齐） */
    public static final String MATERIAL_TYPE_CHAPTER_OUTLINE = "CHAPTER_OUTLINE";

    /** material.sourceType（M2 章纲来源） */
    public static final String SOURCE_TYPE_NOVEL_PARSE = "NOVEL_PARSE";

    /**
     * 初始退避毫秒（生产 1000ms；单元测试可设为 1ms 加速）。
     */
    public long initialBackoffMs = BackoffRetry.DEFAULT_INITIAL_BACKOFF_MS;

    private final NovelParseChapterMapper chapterMapper;
    private final NovelMaterialMapper materialMapper;
    private final SkillEngine skillEngine;
    private final RagContextBuilder ragContextBuilder;

    public DefaultChapterOutlineService(
            NovelParseJobMapper jobMapper,
            ParseEventPublisher eventPublisher,
            NovelParseJobUpdater jobUpdater,
            NovelParseChapterMapper chapterMapper,
            NovelMaterialMapper materialMapper,
            SkillEngine skillEngine,
            RagContextBuilder ragContextBuilder) {
        super(jobMapper, eventPublisher, jobUpdater);
        this.chapterMapper = chapterMapper;
        this.materialMapper = materialMapper;
        this.skillEngine = skillEngine;
        this.ragContextBuilder = ragContextBuilder;
    }

    @Override
    protected ParseStage currentStage() {
        return ParseStage.CHAPTER_OUTLINE;
    }

    @Override
    protected ParseStage nextStageOnSuccess() {
        return ParseStage.CHARACTER_EXTRACT;
    }

    @Override
    public StageExecutionResult doExecute(NovelParseJobDO job) {
        long jobId = job.getId();
        // ① 加载待处理章节（outline_status=0 待生成 / =3 失败重试）
        List<NovelParseChapterDO> chapters = chapterMapper.selectList(
                new LambdaQueryWrapper<NovelParseChapterDO>()
                        .eq(NovelParseChapterDO::getJobId, jobId)
                        .in(NovelParseChapterDO::getOutlineStatus, 0, 3)
                        .orderByAsc(NovelParseChapterDO::getChapterIndex)
        );
        if (chapters.isEmpty()) {
            log.warn("[Outline] jobId={} 无待处理章节，跳过章纲生成", jobId);
            return StageExecutionResult.success();
        }

        int total = chapters.size();
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);

        for (int i = 0; i < chapters.size(); i++) {
            NovelParseChapterDO chapter = chapters.get(i);
            ChapterOutlineContext ctx = ragContextBuilder.build(chapter);

            try {
                String outline = generateOutlineWithRetry(ctx, jobId, chapter.getId(), initialBackoffMs);
                if (outline != null && !outline.isBlank()) {
                    Long materialId = writeOutlineMaterial(job, chapter, outline);
                    markChapterSuccess(chapter.getId(), materialId, outline);
                    successCount.incrementAndGet();
                    eventPublisher.publishChapterDone(
                            jobId, ParseStage.CHAPTER_OUTLINE,
                            chapter.getId(), chapter.getChapterIndex(), "SUCCESS");
                } else {
                    markChapterFailed(chapter, "EMPTY_RESPONSE", "LLM 返回空内容");
                    failCount.incrementAndGet();
                }
            } catch (Exception e) {
                log.error("[Outline] jobId={} chapterId={} 生成失败：{}",
                        jobId, chapter.getId(), e.getMessage());
                markChapterFailed(chapter, "OUTLINE_GEN_FAILED", e.getMessage());
                failCount.incrementAndGet();
            }

            int processed = i + 1;
            eventPublisher.publishStageProgress(
                    jobId, ParseStage.CHAPTER_OUTLINE,
                    processed, total,
                    String.format("章纲进度 %d/%d (成功 %d 失败 %d)", processed, total, successCount.get(), failCount.get()));
        }

        // partial success 视为任务成功，进入下一阶段
        log.info("[Outline] jobId={} 完成：成功 {} 章，失败 {} 章", jobId, successCount.get(), failCount.get());
        return StageExecutionResult.success();
    }

    /**
     * 单章 LLM 调用 + 指数退避 3 次。
     *
     * @param initialBackoffMs 初始退避毫秒（生产 1000ms，单元测试可传 1ms）
     */
    String generateOutlineWithRetry(ChapterOutlineContext ctx, long jobId, long chapterId, long initialBackoffMs) throws Exception {
        return BackoffRetry.execute(
                () -> invokeSkillOnce(ctx, jobId, chapterId),
                BackoffRetry.DEFAULT_MAX_ATTEMPTS,
                initialBackoffMs,
                this::isRetryable,
                null
        );
    }

    /**
     * 兼容旧调用：默认 1000ms 退避。
     */
    String generateOutlineWithRetry(ChapterOutlineContext ctx, long jobId, long chapterId) throws Exception {
        return generateOutlineWithRetry(ctx, jobId, chapterId, BackoffRetry.DEFAULT_INITIAL_BACKOFF_MS);
    }

    /**
     * 单次 skill 调用（构造 prompt vars + 调 LLM + 解析结果）。
     *
     * <p>SkillRequest 设计：</p>
     * <ul>
     *   <li>{@code skillCode} = {@link #SKILL_CODE}</li>
     *   <li>{@code userInput} = 章节正文（chapterContent）</li>
     *   <li>{@code vars} = 模板变量（chapterTitle / chapterIndex / ragContext / headLines / tailLines）</li>
     * </ul>
     */
    String invokeSkillOnce(ChapterOutlineContext ctx, long jobId, long chapterId) {
        NovelParseChapterDO ch = ctx.chapter();
        NovelParseJobDO job = jobMapper.selectById(jobId);
        SkillRequest request = SkillRequest.builder()
                .skillCode(SKILL_CODE)
                .userInput(ch.getChapterContent() == null ? "" : ch.getChapterContent())
                .var("chapterTitle", ch.getChapterTitle() == null ? "" : ch.getChapterTitle())
                .var("chapterIndex", String.valueOf(ch.getChapterIndex()))
                .var("charCount", String.valueOf(ctx.charCount()))
                .var("includeHeadTail", String.valueOf(ctx.includeHeadTail()))
                .var("ragContext", String.join("\n\n", ctx.ragContext()))
                .var("headLines", ctx.headLines() == null ? "" : ctx.headLines())
                .var("tailLines", ctx.tailLines() == null ? "" : ctx.tailLines())
                .modelId(resolveLlmModelId(job))
                .userId(creatorUserId(job))
                .build();
        SkillResponse response = skillEngine.invoke(request);
        if (response == null || response.getContent() == null || response.getContent().isBlank()) {
            throw new RuntimeException("Skill returned empty response (temporarily unavailable, will retry)");
        }
        return response.getContent();
    }

    /**
     * 写章纲到 material 表。
     */
    Long writeOutlineMaterial(NovelParseJobDO job, NovelParseChapterDO chapter, String outline) {
        NovelMaterialDO material = new NovelMaterialDO();
        material.setProjectId(job.getProjectId());
        material.setType(MATERIAL_TYPE_CHAPTER_OUTLINE);
        material.setCode("MIX-CHOUT-" + java.util.UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        material.setTitle("第" + chapter.getChapterIndex() + "章 " + chapter.getChapterTitle() + " - 章纲");
        material.setContent(outline);
        material.setSourceType(SOURCE_TYPE_NOVEL_PARSE);
        material.setStatus((short) 0);  // 草稿
        material.setUseCount(0);
        materialMapper.insert(material);
        return material.getId();
    }

    /**
     * 标记章节章纲生成成功。
     */
    private void markChapterSuccess(Long chapterId, Long materialId, String outline) {
        // 必须直接修改 selectById 拿到的原对象（包含 version），
        // 不能用 new + setVersion() —— BaseAuditEntity.version 是 public final 无 setter。
        NovelParseChapterDO exist = chapterMapper.selectById(chapterId);
        if (exist == null) {
            log.warn("[markChapterSuccess] chapterId={} 不存在，跳过状态更新", chapterId);
            return;
        }
        exist.setOutlineId(materialId);
        exist.setOutlineStatus((short) 2);
        exist.setOutlineContent(outline);
        exist.setOutlineGeneratedTime(OffsetDateTime.now());
        exist.setOutlineError(null);
        int rows = chapterMapper.updateById(exist);
        if (rows == 0) {
            log.warn("[markChapterSuccess] chapterId={} update 影响 0 行（乐观锁冲突 / 记录已删除？）", chapterId);
        }
    }

    /**
     * 标记章节章纲生成失败。
     */
    private void markChapterFailed(NovelParseChapterDO chapter, String errorCode, String errorMessage) {
        // 必须重新 selectById 拿最新 version（乐观锁），否则 updateById 静默失败。
        NovelParseChapterDO exist = chapterMapper.selectById(chapter.getId());
        if (exist == null) {
            log.warn("[markChapterFailed] chapterId={} 不存在，跳过状态更新", chapter.getId());
            return;
        }
        exist.setOutlineStatus((short) 3);
        exist.setOutlineError(errorCode + ": " + errorMessage);
        int rows = chapterMapper.updateById(exist);
        if (rows == 0) {
            log.warn("[markChapterFailed] chapterId={} update 影响 0 行（乐观锁冲突）", chapter.getId());
        }
        eventPublisher.publishChapterDone(
                chapter.getJobId(),
                ParseStage.CHAPTER_OUTLINE,
                chapter.getId(), chapter.getChapterIndex(), "FAILED");
    }

    /**
     * 判断异常是否可重试。
     *
     * <p>可重试：网络超时、限流（429）、LLM 临时不可用。
     * 不可重试：参数错误、权限拒绝、内容审核拒绝。</p>
     */
    boolean isRetryable(Throwable e) {
        if (e == null) return false;
        String msg = e.getMessage();
        if (msg == null) return true;
        String lower = msg.toLowerCase();
        return lower.contains("timeout")
                || lower.contains("rate limit")
                || lower.contains("429")
                || lower.contains("503")
                || lower.contains("temporarily")
                || lower.contains("connection");
    }

    /**
     * 以章节为单位重试章纲生成（异步）。
     *
     * <h2>触发条件</h2>
     * <ul>
     *   <li>章节 {@code outline_status=3}（失败），或 =0（待处理）的章节</li>
     *   <li>{@code outline_status=2}（成功）的章节一律跳过</li>
     *   <li>{@code chapter.jobId} 必须等于传入的 jobId，否则视为跨任务非法操作直接返回</li>
     * </ul>
     *
     * <h2>异步设计</h2>
     * <p>{@code @Async(novelParseExecutor)} 由 Controller 跨 bean 调用触发，
     * HTTP 响应立即返回（{@code 202 Accepted}），实际 LLM 调用在线程池执行。</p>
     *
     * <h2>事件推送</h2>
     * <p>通过 {@code ParseEventPublisher.publishChapterRetry} 推送：
     * <ul>
     *   <li>STARTED — 状态已重置、即将调 LLM</li>
     *   <li>SUCCESS — 章纲生成成功（status=2）</li>
     *   <li>FAILED — 章纲生成仍失败（status=3 + outline_error 已写入）</li>
     * </ul>
     *
     * <h2>并发安全</h2>
     * <p>若同时有两个重试请求指向同一章节，后到的 UPDATE 会被 MyBatis-Plus {@code @Version}
     * 乐观锁拦截（{@code MP_OPTLOCK_VERSION_ORIGINAL not found}），
     * 异常被本方法捕获后写入 outline_error，不阻塞前端。</p>
     *
     * @param jobId 解析任务 id
     * @param chapterId 章节 id
     */
    @Override
    @Async("novelParseExecutor")
    public void retryChapterOutline(long jobId, long chapterId) {
        log.info("[Outline/Retry] jobId={} chapterId={} 开始单章重试", jobId, chapterId);

        try {
            // ① 校验 + 加载章节
            NovelParseChapterDO chapter = chapterMapper.selectById(chapterId);
            if (chapter == null || !Objects.equals(chapter.getJobId(), jobId)) {
                log.warn("[Outline/Retry] chapterId={} 不存在或不属于 jobId={}，跳过", chapterId, jobId);
                eventPublisher.publishChapterRetry(jobId, chapterId, null, "REJECTED", "章节不存在或不属于该任务");
                return;
            }
            Short status = chapter.getOutlineStatus();
            if (status != null && status == 2) {
                log.warn("[Outline/Retry] chapterId={} 已成功 (status=2)，不重试", chapterId);
                eventPublisher.publishChapterRetry(jobId, chapterId, chapter.getChapterIndex(), "REJECTED", "章节已成功，无需重试");
                return;
            }

            NovelParseJobDO job = jobMapper.selectById(jobId);
            if (job == null) {
                log.warn("[Outline/Retry] jobId={} 不存在，跳过", jobId);
                eventPublisher.publishChapterRetry(jobId, chapterId, null, "REJECTED", "任务不存在");
                return;
            }

            // ② 重置状态：status=3 → 0，error 清空（status=0 直接跳过 reset）
            if (status != null && status == 3) {
                chapter.setOutlineStatus((short) 0);
                chapter.setOutlineError(null);
                int resetRows = chapterMapper.updateById(chapter);
                if (resetRows == 0) {
                    log.warn("[Outline/Retry] chapterId={} 重置状态失败（乐观锁冲突），跳过", chapter.getId());
                    eventPublisher.publishChapterRetry(jobId, chapter.getId(), chapter.getChapterIndex(), "FAILED", "重置失败，乐观锁冲突");
                    return;
                }
            }

            // ③ SSE 推送 retry started
            eventPublisher.publishChapterRetry(
                    jobId, chapter.getId(), chapter.getChapterIndex(), "STARTED", null);

            // ④ 构造 RAG 上下文 + 调 LLM（与 doExecute 复用 generateOutlineWithRetry）
            ChapterOutlineContext ctx = ragContextBuilder.build(chapter);
            String outline = generateOutlineWithRetry(ctx, jobId, chapter.getId(), initialBackoffMs);

            // ⑤ 写 material + 标记成功 / 失败
            if (outline != null && !outline.isBlank()) {
                Long materialId = writeOutlineMaterial(job, chapter, outline);
                markChapterSuccess(chapter.getId(), materialId, outline);
                eventPublisher.publishChapterRetry(
                        jobId, chapter.getId(), chapter.getChapterIndex(), "SUCCESS", null);
                log.info("[Outline/Retry] jobId={} chapterId={} 重试成功 (materialId={})",
                        jobId, chapter.getId(), materialId);
            } else {
                String err = "LLM 返回空内容";
                markChapterFailed(chapter, "EMPTY_RESPONSE", err);
                eventPublisher.publishChapterRetry(
                        jobId, chapter.getId(), chapter.getChapterIndex(), "FAILED", err);
                log.warn("[Outline/Retry] jobId={} chapterId={} 重试仍失败：{}", jobId, chapter.getId(), err);
            }
        } catch (Exception e) {
            log.error("[Outline/Retry] jobId={} chapterId={} 重试异常：{}",
                    jobId, chapterId, e.getMessage(), e);
            // 异常兜底：写 status=3 + outline_error，推 SSE FAILED
            try {
                NovelParseChapterDO ch = chapterMapper.selectById(chapterId);
                if (ch != null && Objects.equals(ch.getJobId(), jobId)) {
                    markChapterFailed(ch, "OUTLINE_RETRY_FAILED", e.getMessage());
                }
            } catch (Exception inner) {
                log.error("[Outline/Retry] 写失败状态异常", inner);
            }
            eventPublisher.publishChapterRetry(jobId, chapterId, null, "FAILED", e.getMessage());
        }
    }
}
