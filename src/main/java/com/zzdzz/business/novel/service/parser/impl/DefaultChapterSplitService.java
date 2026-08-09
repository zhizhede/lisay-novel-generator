package com.zzdzz.business.novel.service.parser.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.zzdzz.business.novel.persistence.entity.NovelParseChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelParseJobMapper;
import com.zzdzz.business.novel.service.parser.ChapterSplitService;
import com.zzdzz.business.novel.service.parser.internal.AbstractParseStageService;
import com.zzdzz.business.novel.service.parser.internal.ChapterMatch;
import com.zzdzz.business.novel.service.parser.internal.ChapterRegexRegistry;
import com.zzdzz.business.novel.service.parser.internal.CharsetDetector;
import com.zzdzz.business.novel.service.parser.internal.ParseEventPublisher;
import com.zzdzz.business.novel.service.parser.internal.ParseStage;
import com.zzdzz.business.novel.service.parser.internal.NovelParseJobUpdater;
import com.zzdzz.business.novel.service.parser.internal.ParseStatus;
import com.zzdzz.business.novel.service.parser.internal.StageExecutionResult;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 切章阶段默认实现。
 *
 * <h2>流程</h2>
 * <ol>
 *   <li>从 {@code tmp/novel-parse/{jobId}.txt} 读取上传文件（M2.2 简化方案）</li>
 *   <li>{@link CharsetDetector} 检测字符集（BOM → UTF-8 → GBK）</li>
 *   <li>{@link ChapterRegexRegistry} 流式匹配每行 → 切章</li>
 *   <li>单章 &gt; 50KB 强制 flush（避免内存爆炸）</li>
 *   <li>批量插入 {@code novel_parse_chapter}（每章 1 条）</li>
 *   <li>更新 {@code novel_parse_job.total_chapters / total_characters}</li>
 *   <li>发布 {@code REVIEW_WAIT} 事件（含 30s 倒计时）</li>
 * </ol>
 *
 * <h2>性能预算</h2>
 * <p>200 万字 = 4MB → 流式读取 + 50KB 单章缓冲 → 切章 &lt; 1 分钟（纯本地正则）。</p>
 *
 * <h2>M2.7 升级</h2>
 * <p>当前文件路径用临时目录硬编码；M2.7 上传接口接入后改用 {@code job.filePath}（DDL 加字段）。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Service
public class DefaultChapterSplitService extends AbstractParseStageService implements ChapterSplitService {

    /** 单章缓冲上限（字节） */
    private static final int MAX_CHAPTER_BUFFER_BYTES = 50 * 1024;

    /** 临时文件目录（M2.7 接入上传接口后改用 DB filePath） */
    private static final Path TMP_DIR = Paths.get(System.getProperty("java.io.tmpdir", "C:/tmp"), "novel-parse");

    private final NovelParseChapterMapper chapterMapper;
    private final ObjectMapper objectMapper;

    public DefaultChapterSplitService(NovelParseJobMapper jobMapper,
                                      ParseEventPublisher eventPublisher,
                                      NovelParseJobUpdater jobUpdater,
                                      NovelParseChapterMapper chapterMapper,
                                      ObjectMapper objectMapper) {
        super(jobMapper, eventPublisher, jobUpdater);
        this.chapterMapper = chapterMapper;
        this.objectMapper = objectMapper;
    }

    @Override
    protected ParseStage currentStage() {
        return ParseStage.CHAPTER_SPLIT;
    }

    @Override
    protected ParseStage nextStageOnSuccess() {
        return ParseStage.REVIEW_WAITING;
    }

    @Override
    public StageExecutionResult doExecute(NovelParseJobDO job) {
        long jobId = job.getId();
        Path filePath = resolveFilePath(jobId);
        if (!Files.exists(filePath)) {
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_FILE_NOT_FOUND",
                    "切章文件不存在: " + filePath);
        }
        log.info("[Parse/Split] jobId={} 开始切章：file={}", jobId, filePath);

        List<NovelParseChapterDO> chapters;
        try (InputStream in = new FileInputStream(filePath.toFile())) {
            chapters = splitStream(jobId, in);
        } catch (IOException e) {
            log.error("[Parse/Split] jobId={} 读取文件失败", jobId, e);
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_FILE_READ_FAILED",
                    "读取文件失败: " + e.getMessage());
        }

        if (chapters.isEmpty()) {
            return StageExecutionResult.failure(
                    "NOVEL_PARSE_NO_CHAPTER_DETECTED",
                    "未识别到任何章节标记");
        }

        // 批量入库
        for (NovelParseChapterDO chapter : chapters) {
            chapterMapper.insert(chapter);
        }
        log.info("[Parse/Split] jobId={} 切章完成：共 {} 章", jobId, chapters.size());

        // 更新 job 总数 + status
        int totalChars = chapters.stream().mapToInt(NovelParseChapterDO::getCharCount).sum();
        updateJobTotals(jobId, chapters.size(), totalChars);

        // 发布 REVIEW_WAIT 事件（30s 倒计时）
        // 注意：chapters 已入库（带 id），可放入 payload 给前端做精确引用
        OffsetDateTime deadline = OffsetDateTime.now().plusSeconds(30);
        ObjectNode chaptersPayload = buildChaptersPayload(chapters);
        eventPublisher.publishReviewWait(jobId, deadline, chaptersPayload);
        log.info("[Parse/Split] jobId={} 进入审核等待，deadline={}", jobId, deadline);

        return StageExecutionResult.success();
    }

    /**
     * 核心：流式分片切章。
     *
     * @param jobId 任务 id
     * @param in    输入流（流式读取 + 自动关闭）
     * @return 章节列表
     */
    List<NovelParseChapterDO> splitStream(long jobId, InputStream in) throws IOException {
        List<NovelParseChapterDO> result = new ArrayList<>();
        try (BufferedReader reader = CharsetDetector.open(in)) {
            String currentTitle = null;
            StringBuilder buffer = new StringBuilder();
            long startOffset = 0;
            long currentOffset = 0;
            int chapterNo = 0;
            String line;
            while ((line = reader.readLine()) != null) {
                long lineLen = line.getBytes(StandardCharsets.UTF_8).length + 1; // +1 for \n
                Optional<ChapterMatch> match = ChapterRegexRegistry.match(line);
                if (match.isPresent()) {
                    // flush 上一章（仅当之前识别到章节标题）
                    if (currentTitle != null) {
                        chapterNo++;
                        result.add(buildChapter(jobId, chapterNo, currentTitle,
                                buffer.toString(), startOffset, currentOffset));
                    }
                    currentTitle = match.get().title();
                    buffer.setLength(0);
                    startOffset = currentOffset;
                } else {
                    if (buffer.length() + lineLen > MAX_CHAPTER_BUFFER_BYTES) {
                        // 异常长章强制 flush
                        chapterNo++;
                        result.add(buildChapter(jobId, chapterNo,
                                (currentTitle == null ? "[未识别章节]" : currentTitle) + " [TRUNCATED]",
                                buffer.toString(), startOffset, currentOffset));
                        buffer.setLength(0);
                        startOffset = currentOffset;
                    }
                    buffer.append(line).append('\n');
                }
                currentOffset += lineLen;
            }
            // flush 最后章节（仅当至少识别到 1 个章节标题时）
            if (currentTitle != null) {
                chapterNo++;
                result.add(buildChapter(jobId, chapterNo, currentTitle,
                        buffer.toString(), startOffset, currentOffset));
            }
        }
        return result;
    }

    /**
     * 构造章节 DO。
     */
    private NovelParseChapterDO buildChapter(long jobId, int chapterNo, String title,
                                              String content, long startOffset, long endOffset) {
        NovelParseChapterDO chapter = new NovelParseChapterDO();
        chapter.setJobId(jobId);
        chapter.setChapterIndex(chapterNo);
        chapter.setChapterTitle(title == null ? "第" + chapterNo + "章" : title);
        chapter.setChapterContent(content);
        chapter.setCharCount(content.length());
        chapter.setStartOffset(startOffset);
        chapter.setEndOffset(endOffset);
        chapter.setUserModified((short) 0);
        chapter.setOutlineStatus((short) 0);  // 待生成
        chapter.setReviewStatus((short) 0);    // 待审核
        return chapter;
    }

    /**
     * 解析上传文件路径（M2.2 简化：硬编码临时目录）。
     */
    Path resolveFilePath(long jobId) {
        return TMP_DIR.resolve(jobId + ".txt");
    }

    /**
     * 更新 job 的总数 + 切章后 status=running（等待审核）。
     */
    private void updateJobTotals(long jobId, int totalChapters, int totalCharacters) {
        NovelParseJobDO job = jobMapper.selectById(jobId);
        if (job == null) return;
        job.setTotalChapters(totalChapters);
        job.setTotalCharacters(totalCharacters);
        job.setStatus(ParseStatus.RUNNING.code());
        jobMapper.updateById(job);
    }

    /**
     * 构造章节摘要 JSON（用于 REVIEW_WAIT 事件 payload）。
     */
    private ObjectNode buildChaptersPayload(List<NovelParseChapterDO> chapters) {
        ObjectNode root = objectMapper.createObjectNode();
        ArrayNode array = root.putArray("chapters");
        for (NovelParseChapterDO c : chapters) {
            ObjectNode node = array.addObject();
            node.put("id", c.getId());   // 入库后才有 id
            node.put("chapterIndex", c.getChapterIndex());
            node.put("title", c.getChapterTitle());
            node.put("charCount", c.getCharCount());
        }
        return root;
    }
}