package com.zzdzz.business.novel.service.parser.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
import java.util.List;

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
        long jobId = saveToTempFile(file, form.getProjectId(), currentUserId);

        // ② 启动 Orchestrator 异步执行
        orchestrator.runPipeline(jobId);

        return jobId;
    }

    /**
     * 保存上传文件 + 创建 job 记录。
     *
     * @return jobId（Snowflake）
     */
    long saveToTempFile(MultipartFile file, Long projectId, Long userId) {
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
        job.setConfig("{}");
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
}