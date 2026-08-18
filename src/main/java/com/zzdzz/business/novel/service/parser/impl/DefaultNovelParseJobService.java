package com.zzdzz.business.novel.service.parser.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.zzdzz.business.novel.api.dto.ParseJobDetailDTO;
import com.zzdzz.business.novel.api.form.ParseStartForm;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelParseCharacterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseCharacterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.NovelParseJobService;
import com.zzdzz.business.novel.service.parser.internal.NovelParseOrchestrator;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.ParseStatus;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 默认解析任务服务实现（M2.7）。
 *
 * <h2>职责</h2>
 * <ol>
 *   <li><b>上传文件</b>：保存到 {@code /tmp/novel-parse/{jobId}.txt}</li>
 *   <li><b>创建 job</b>：写 novel_parse_job（status=PENDING + stage=PENDING）</li>
 *   <li><b>启动 Orchestrator</b>：{@code runPipeline(jobId)} 异步执行 4 阶段</li>
 *   <li><b>查询/列表</b>：getJobDetail / listJobs</li>
 *   <li><b>暂停/恢复/取消</b>：更新 status + 清理倒计时</li>
 * </ol>
 *
 * <h2>异常处理</h2>
 * <p>文件保存失败 → {@link BizException} ({@code NOVEL_PARSE_FILE_INVALID})；</p>
 * <p>项目不存在或无权限 → {@link BizException} ({@code FORBIDDEN})。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DefaultNovelParseJobService implements NovelParseJobService {

    /** 临时文件目录（容器内 /tmp/novel-parse/） */
    public static final Path TMP_DIR = Paths.get(System.getProperty("java.io.tmpdir"), "novel-parse");

    /** 默认状态机初始值 */
    public static final String INITIAL_STAGE = "PENDING";
    public static final short INITIAL_STATUS = 0;  // PENDING

    private final NovelParseJobMapper jobMapper;
    private final NovelParseChapterMapper chapterMapper;
    private final NovelParseCharacterMapper characterMapper;
    private final NovelParseOrchestrator orchestrator;
    private final ParseEventPublisher eventPublisher;

    @Override
    @Transactional
    public long startJob(ParseStartForm form) {
        Long currentUserId = UserContext.getUserId();
        if (currentUserId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }

        MultipartFile file = form.getFile();
        if (file == null || file.isEmpty()) {
            throw new BizException(ResultCode.NOVEL_PARSE_FILE_INVALID);
        }

        // ① 保存文件
        long jobId = saveToTempFile(file, form.getProjectId(), currentUserId, form.getLlmModelId());

        // ② 启动 Orchestrator 异步执行 —— 必须在主事务 commit 之后才发起！
        //
        // 关键时序（2026-08-09 真实教训）：
        //   - startJob() 在 @Transactional 内，先 insert job，再调 orchestrator.runPipeline()
        //   - runPipeline() 是 @Async("novelParseExecutor") 跨线程异步执行
        //   - 如果直接同步调用 runPipeline()，异步线程会在主事务 commit 前进入 Pipeline
        //   - 异步线程的 REQUIRES_NEW 事务查不到主线程未 commit 的 insert →
        //     jobMapper.selectById 返回 null → 抛 "Parse job not found" → 异步线程内被吞
        //     → 主线程 try-catch 抓不到 → 任务永远卡 PENDING 僵尸
        //
        // 解法：用 TransactionSynchronizationManager.afterCommit 钩子，
        //      确保 runPipeline() 在主事务 commit 之后才异步发起，
        //      异步线程 SELECT 时能读到已 commit 的 job 记录。
        final long finalJobId = jobId;
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    startOrchestratorAfterCommit(finalJobId);
                }
            });
            log.info("[ParseJob] jobId={} 已注册 afterCommit 钩子，事务提交后异步启动 Pipeline", finalJobId);
        } else {
            // 兜底：如果当前没有事务同步（不太可能，但保留路径）
            log.warn("[ParseJob] jobId={} 当前未激活 TransactionSynchronization，立即异步启动 Pipeline", finalJobId);
            startOrchestratorAfterCommit(finalJobId);
        }

        return jobId;
    }

    /**
     * 主事务 commit 后再异步启动 orchestrator。
     *
     * <p>从 afterCommit 钩子调用，{@code @Async("novelParseExecutor")} 在这个上下文里
     * 必须显式通过 Spring 代理发起（直接 {@code orchestrator.runPipeline()} 在 self-invocation
     * 边界可能绕过代理 → @Async 失效）。这里 orchestrator 是注入的另一个 bean，
     * 跨 bean 调用会正常走代理，@Async 应生效。</p>
     */
    private void startOrchestratorAfterCommit(long jobId) {
        log.info("[ParseJob] jobId={} 主事务已 commit，立即异步启动 Pipeline", jobId);
        try {
            orchestrator.runPipeline(jobId);
        } catch (Exception e) {
            log.error("[ParseJob] jobId={} 启动 orchestrator 失败，立即标记 FAILED", jobId, e);
            try {
                jobMapper.update(null,
                        new LambdaUpdateWrapper<NovelParseJobDO>()
                                .eq(NovelParseJobDO::getId, jobId)
                                .set(NovelParseJobDO::getStage, "FAILED")
                                .set(NovelParseJobDO::getStatus, ParseStatus.FAILED.code())
                                .set(NovelParseJobDO::getEndTime, OffsetDateTime.now())
                                .set(NovelParseJobDO::getErrorMessage, "Orchestrator 启动失败: " + e.getMessage())
                );
            } catch (Exception nested) {
                log.error("[ParseJob] jobId={} 标记 FAILED 也失败（事务已 commit，但 update 异常）", jobId, nested);
            }
        }
    }

    /**
     * 保存上传文件 + 创建 job 记录。
     *
     * @param file       上传的 TXT 文件
     * @param projectId  关联项目 id
     * @param userId     当前用户 id
     * @param llmModelId 用户指定用于解析的模型 id（可选，null → 各阶段用默认模型）
     * @return jobId（AUTO 自增主键）
     */
    long saveToTempFile(MultipartFile file, Long projectId, Long userId, Long llmModelId) {
        try {
            Files.createDirectories(TMP_DIR);
        } catch (IOException e) {
            throw new BizException(ResultCode.NOVEL_PARSE_FILE_INVALID, "临时目录创建失败");
        }

        String originalName = file.getOriginalFilename() == null ? "unknown.txt" : file.getOriginalFilename();
        // 计算 SHA-256（用于去重）
        String sha256;
        try {
            sha256 = computeSha256(file);
        } catch (IOException | NoSuchAlgorithmException e) {
            log.warn("[ParseJob] SHA-256 计算失败，跳过去重校验", e);
            sha256 = null;
        }

        // 查重：(projectId, fileName) 唯一约束冲突防护
        NovelParseJobDO existing = jobMapper.selectOne(
                new LambdaQueryWrapper<NovelParseJobDO>()
                        .eq(NovelParseJobDO::getProjectId, projectId)
                        .eq(NovelParseJobDO::getFileName, originalName)
                        .eq(NovelParseJobDO::getDeleted, (short) 0)
                        .last("LIMIT 1")
        );
        if (existing != null) {
            ParseStage existingStage = safeParseStage(existing.getStage());
            if (isRunningStage(existingStage)) {
                // [2026-08-19 放宽] 同名任务仍在运行 → 不抛 6208 拒绝，
                // 自动重命名新文件（如 序章.txt → 序章(1).txt）后正常新建。
                // 背景：任务卡在 CHARACTER_EXTRACT 等阶段时用户无法删除旧任务，
                //       也无法重传同名文件，只能干等。重命名后两条任务并存。
                originalName = uniqueFileName(projectId, originalName);
                log.info("[ParseJob] 已有同名运行中任务（oldJobId={}, stage={}），新任务重命名为 {}",
                        existing.getId(), existingStage, originalName);
            } else {
                // 僵尸任务（PENDING，job 创建后 orchestrator 未启动）或失败/完成：自动软删，让用户重传
                log.info("[ParseJob] 清理已结束的同名任务 oldJobId={} stage={}", existing.getId(), existingStage);
                softDeleteJob(existing.getId(), userId);
                // 已完成：友好提示（但因下面会软删，理论上不会走到这里，留作兜底）
                if (existingStage == ParseStage.COMPLETED) {
                    log.warn("[ParseJob] 软删除已完成任务 oldJobId={}，前端可提示用户先去结果页查看", existing.getId());
                }
            }
        }

        // 创建 job 记录（id 由 MP 自动赋值）
        NovelParseJobDO job = new NovelParseJobDO();
        job.setProjectId(projectId);
        job.setFileName(originalName);
        job.setFileSize(file.getSize());
        job.setFileEncoding("UTF-8");
        job.setFileSha256(sha256);
        job.setStage(INITIAL_STAGE);
        job.setStatus(INITIAL_STATUS);
        job.setProgress((short) 0);
        job.setCurrentStage(INITIAL_STAGE);
        job.setConfig(llmModelId == null ? "{}" : "{\"llmModelId\":" + llmModelId + "}");
        job.setResultSummary("{}");
        job.setStartTime(OffsetDateTime.now());
        jobMapper.insert(job);

        long jobId = job.getId();
        Path target = TMP_DIR.resolve(jobId + ".txt");
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.error("[ParseJob] jobId={} 文件保存失败", jobId, e);
            throw new BizException(ResultCode.NOVEL_PARSE_FILE_INVALID,
                    "文件保存失败：" + e.getMessage());
        }
        log.info("[ParseJob] jobId={} 文件保存成功 path={} size={}B", jobId, target, file.getSize());
        return jobId;
    }

    @Override
    public ParseJobDetailDTO getJobDetail(long jobId) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) {
            throw new BizException(ResultCode.NOVEL_PARSE_JOB_NOT_FOUND);
        }
        // 权限校验：仅创建人或 admin 可看
        Long currentUserId = UserContext.getUserId();
        if (currentUserId != null && !UserContext.isAdmin()
                && !currentUserId.equals(job.getCreatedBy())) {
            throw new BizException(ResultCode.FORBIDDEN);
        }

        ParseJobDetailDTO dto = ParseJobDetailDTO.builder()
                .job(ParseJobDetailDTO.fromJob(job))
                .progress(job.getProgress())
                .currentStage(job.getCurrentStage())
                .currentChapterIndex(job.getCurrentChapterIndex())
                .build();

        // 加载章节
        List<NovelParseChapterDO> chapters = chapterMapper.selectList(
                new LambdaQueryWrapper<NovelParseChapterDO>()
                        .eq(NovelParseChapterDO::getJobId, jobId)
                        .eq(NovelParseChapterDO::getDeleted, 0)
                        .orderByAsc(NovelParseChapterDO::getChapterIndex)
        );
        List<ParseJobDetailDTO.ChapterInfo> chapterInfos = new ArrayList<>();
        for (NovelParseChapterDO ch : chapters) {
            chapterInfos.add(ParseJobDetailDTO.ChapterInfo.builder()
                    .id(ch.getId())
                    .chapterIndex(ch.getChapterIndex())
                    .chapterTitle(ch.getChapterTitle())
                    .charCount(ch.getCharCount())
                    .outlineStatus(ch.getOutlineStatus())
                    .outlineContent(ch.getOutlineContent())
                    .outlineId(ch.getOutlineId())
                    .reviewStatus(ch.getReviewStatus())
                    .build());
        }
        dto = dto.toBuilder().chapters(chapterInfos).build();

        // 加载人物
        List<NovelParseCharacterDO> characters = characterMapper.selectList(
                new LambdaQueryWrapper<NovelParseCharacterDO>()
                        .eq(NovelParseCharacterDO::getJobId, jobId)
                        .eq(NovelParseCharacterDO::getDeleted, 0)
                        .orderByDesc(NovelParseCharacterDO::getImportance)
        );
        List<ParseJobDetailDTO.CharacterInfo> charInfos = new ArrayList<>();
        for (NovelParseCharacterDO ch : characters) {
            charInfos.add(ParseJobDetailDTO.CharacterInfo.builder()
                    .id(ch.getId())
                    .characterName(ch.getCharacterName())
                    .importance(ch.getImportance())
                    .isProtagonist(ch.getIsProtagonist())
                    .description(ch.getDescription())
                    .materialId(ch.getMaterialId())
                    .build());
        }
        return dto.toBuilder().characters(charInfos).build();
    }

    @Override
    public void pauseJob(long jobId) {
        NovelParseJobDO job = checkOwnership(jobId);
        if (job.getStatus() == null || ParseStatus.fromCode(job.getStatus()) != ParseStatus.RUNNING) {
            throw new BizException(ResultCode.NOVEL_PARSE_JOB_INVALID_STATE);
        }
        job.setStatus(ParseStatus.PAUSED.code());
        jobMapper.updateById(job);
        log.info("[ParseJob] jobId={} 已暂停", jobId);
    }

    @Override
    public void resumeJob(long jobId) {
        NovelParseJobDO job = checkOwnership(jobId);
        if (ParseStatus.fromCode(job.getStatus()) != ParseStatus.PAUSED) {
            throw new BizException(ResultCode.NOVEL_PARSE_JOB_INVALID_STATE);
        }
        job.setStatus(ParseStatus.RUNNING.code());
        jobMapper.updateById(job);
        // 异步推后续阶段
        orchestrator.runPipeline(jobId);
        log.info("[ParseJob] jobId={} 已恢复", jobId);
    }

    @Override
    public void cancelJob(long jobId) {
        NovelParseJobDO job = checkOwnership(jobId);
        ParseStatus status = ParseStatus.fromCode(job.getStatus());
        if (status != ParseStatus.PENDING && status != ParseStatus.PAUSED && status != ParseStatus.RUNNING) {
            throw new BizException(ResultCode.NOVEL_PARSE_JOB_INVALID_STATE);
        }
        job.setStatus(ParseStatus.CANCELED.code());
        job.setEndTime(OffsetDateTime.now());
        jobMapper.updateById(job);
        log.info("[ParseJob] jobId={} 已取消", jobId);
    }

    @Override
    public void deleteJob(long jobId) {
        NovelParseJobDO job = checkOwnership(jobId);
        Long currentUserId = UserContext.getUserId();
        String operator = currentUserId == null ? "system" : String.valueOf(currentUserId);

        // [2026-08-19 放宽] 运行中任务也允许删除，不再拦截。
        // 背景：任务卡在 CHARACTER_EXTRACT 等阶段时（LLM 调用挂起/线程未退出），
        //       status 仍是 RUNNING，旧逻辑按 stage 判断"运行中"→ 删除被拒，
        //       且同名重传也被 6208 拒绝，用户完全无法自救。
        // 策略：软删 + 置 CANCELED。异步 Pipeline 线程下一次 jobUpdater.selectById
        //       （MP 逻辑删除自动过滤 deleted=1 → 返回 null）即停止推进，不会"复活"记录。
        ParseStatus status = job.getStatus() == null ? null : ParseStatus.fromCode(job.getStatus());
        boolean alive = status == ParseStatus.PENDING || status == ParseStatus.RUNNING || status == ParseStatus.PAUSED;

        int affected;
        if (alive) {
            affected = jobMapper.update(null,
                    new LambdaUpdateWrapper<NovelParseJobDO>()
                            .eq(NovelParseJobDO::getId, jobId)
                            .eq(NovelParseJobDO::getDeleted, (short) 0)
                            .set(NovelParseJobDO::getDeleted, (short) 1)
                            .set(NovelParseJobDO::getStatus, ParseStatus.CANCELED.code())
                            .set(NovelParseJobDO::getEndTime, OffsetDateTime.now())
                            .set(NovelParseJobDO::getUpdatedBy, operator)
            );
        } else {
            affected = jobMapper.update(null,
                    new LambdaUpdateWrapper<NovelParseJobDO>()
                            .eq(NovelParseJobDO::getId, jobId)
                            .eq(NovelParseJobDO::getDeleted, (short) 0)
                            .set(NovelParseJobDO::getDeleted, (short) 1)
                            .set(NovelParseJobDO::getUpdatedBy, operator)
            );
        }
        if (affected == 0) {
            // 已被并发删除
            log.warn("[ParseJob] jobId={} 删除失败（影响行数=0，可能已被其他操作软删）", jobId);
            return;
        }

        // 同步软删章节/人物子表，避免历史数据残留
        chapterMapper.update(null,
                new LambdaUpdateWrapper<NovelParseChapterDO>()
                        .eq(NovelParseChapterDO::getJobId, jobId)
                        .eq(NovelParseChapterDO::getDeleted, (short) 0)
                        .set(NovelParseChapterDO::getDeleted, (short) 1)
                        .set(NovelParseChapterDO::getUpdatedBy,
                                currentUserId == null ? "system" : String.valueOf(currentUserId))
        );
        characterMapper.update(null,
                new LambdaUpdateWrapper<NovelParseCharacterDO>()
                        .eq(NovelParseCharacterDO::getJobId, jobId)
                        .eq(NovelParseCharacterDO::getDeleted, (short) 0)
                        .set(NovelParseCharacterDO::getDeleted, (short) 1)
                        .set(NovelParseCharacterDO::getUpdatedBy,
                                currentUserId == null ? "system" : String.valueOf(currentUserId))
        );

        log.info("[ParseJob] jobId={} 已软删除（fileName={}, stage={}, status={}）",
                jobId, job.getFileName(), job.getStage(), status);
    }

    @Override
    public List<ParseJobDetailDTO> listJobs(Long projectId, int page, int size) {
        Long currentUserId = UserContext.getUserId();
        if (currentUserId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        LambdaQueryWrapper<NovelParseJobDO> wrapper = new LambdaQueryWrapper<>();
        if (projectId != null) {
            wrapper.eq(NovelParseJobDO::getProjectId, projectId);
        }
        if (!UserContext.isAdmin()) {
            wrapper.eq(NovelParseJobDO::getCreatedBy, currentUserId);
        }
        wrapper.orderByDesc(NovelParseJobDO::getCreateTime);

        IPage<NovelParseJobDO> pageResult = jobMapper.selectPage(
                new Page<>(page, size), wrapper);

        List<ParseJobDetailDTO> result = new ArrayList<>();
        for (NovelParseJobDO job : pageResult.getRecords()) {
            result.add(ParseJobDetailDTO.builder()
                    .job(ParseJobDetailDTO.fromJob(job))
                    .progress(job.getProgress())
                    .currentStage(job.getCurrentStage())
                    .currentChapterIndex(job.getCurrentChapterIndex())
                    .build());
        }
        return result;
    }

    /**
     * 校验任务存在 + 当前用户是创建者。
     */
    NovelParseJobDO checkOwnership(long jobId) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) {
            throw new BizException(ResultCode.NOVEL_PARSE_JOB_NOT_FOUND);
        }
        Long currentUserId = UserContext.getUserId();
        if (currentUserId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED, "未登录");
        }
        if (!UserContext.isAdmin() && !currentUserId.equals(job.getCreatedBy())) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        return job;
    }

    /**
     * 计算文件 SHA-256。
     */
    String computeSha256(MultipartFile file) throws IOException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = file.getInputStream()) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) {
                digest.update(buffer, 0, read);
            }
        }
        byte[] hashBytes = digest.digest();
        StringBuilder sb = new StringBuilder();
        for (byte b : hashBytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    /**
     * 安全解析 stage 字符串为枚举，失败时返回 UNKNOWN。
     */
    private ParseStage safeParseStage(String stageStr) {
        if (stageStr == null || stageStr.isBlank()) {
            return null;
        }
        try {
            return ParseStage.valueOf(stageStr);
        } catch (IllegalArgumentException e) {
            log.warn("[ParseJob] 未识别的 stage 值: {}", stageStr);
            return null;
        }
    }

    /**
     * 判断 stage 是否处于"真正运行中"。
     *
     * <p><b>PENDING 不算运行中</b>：PENDING 是 job 创建后但 orchestrator 还未推进的状态，
     * 可能因 {@code @Async} 异常 / 线程池满 / 重启丢失等原因永久卡住。
     * 把 PENDING 归类为"可清理"——用户能删除僵尸任务、重新上传同名文件。</p>
     *
     * <p>真正运行中 = UPLOADED / CHAPTER_SPLIT / REVIEW_WAITING / CHAPTER_OUTLINE / CHARACTER_EXTRACT / BOOK_OUTLINE
     * 终止态 = PENDING（僵尸）/ COMPLETED / FAILED</p>
     */
    private boolean isRunningStage(ParseStage stage) {
        if (stage == null) {
            return false;
        }
        return stage == ParseStage.UPLOADED
                || stage == ParseStage.CHAPTER_SPLIT
                || stage == ParseStage.REVIEW_WAITING
                || stage == ParseStage.CHAPTER_OUTLINE
                || stage == ParseStage.CHARACTER_EXTRACT
                || stage == ParseStage.BOOK_OUTLINE;
    }

    /**
     * [2026-08-19 新增] 在 projectId 内为文件名生成唯一名称。
     *
     * <p>同名任务（运行中）不再拒绝，而是追加序号：{@code 序章.txt} → {@code 序章(1).txt} →
     * {@code 序章(2).txt} …，直到与已有未删任务文件名不冲突。</p>
     */
    private String uniqueFileName(Long projectId, String originalName) {
        List<NovelParseJobDO> jobs = jobMapper.selectList(
                new LambdaQueryWrapper<NovelParseJobDO>()
                        .eq(NovelParseJobDO::getProjectId, projectId)
                        .eq(NovelParseJobDO::getDeleted, (short) 0)
                        .select(NovelParseJobDO::getFileName)
        );
        Set<String> used = new HashSet<>();
        for (NovelParseJobDO j : jobs) {
            if (j.getFileName() != null) {
                used.add(j.getFileName());
            }
        }
        if (!used.contains(originalName)) {
            return originalName;
        }
        int dot = originalName.lastIndexOf('.');
        String base = dot > 0 ? originalName.substring(0, dot) : originalName;
        String ext = dot > 0 ? originalName.substring(dot) : "";
        for (int i = 1; ; i++) {
            String candidate = base + "(" + i + ")" + ext;
            if (!used.contains(candidate)) {
                return candidate;
            }
        }
    }

    /**
     * 软删除指定 job 记录（用于同名失败任务清理）。
     */
    private void softDeleteJob(Long jobId, Long operatorUserId) {
        int affected = jobMapper.update(null,
                new LambdaUpdateWrapper<NovelParseJobDO>()
                        .eq(NovelParseJobDO::getId, jobId)
                        .eq(NovelParseJobDO::getDeleted, (short) 0)
                        .set(NovelParseJobDO::getDeleted, (short) 1)
                        .set(NovelParseJobDO::getUpdatedBy, String.valueOf(operatorUserId))
        );
        log.info("[ParseJob] 软删除 jobId={} affected={}", jobId, affected);
    }
}