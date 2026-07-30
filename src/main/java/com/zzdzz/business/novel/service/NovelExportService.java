package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.business.novel.common.NovelConstants;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterVersionDO;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterVersionMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 成品小说导出服务（V1：txt / md 平铺导出）。
 *
 * <p>V1 设计要点：
 * <ul>
 *   <li>按 {@code chapterNo} 升序平铺（不按卷分组；卷分组留给 V2）</li>
 *   <li>仅导出 {@code current_version_id IS NOT NULL} 的章节</li>
 *   <li>默认筛选 {@code status = STATUS_PUBLISHED}（=4），可覆盖</li>
 *   <li>{@code txt}：纯文本，章节间用 20 个 {@code -} 分隔</li>
 *   <li>{@code md}：markdown，{@code # 项目 / ## 第 N 章 / ---} 三层结构</li>
 *   <li>filename 包含项目标题（安全化）+ 时间戳，避免多文件覆盖</li>
 * </ul>
 *
 * <p>V2 演进：epub 格式 / 按卷分组 / 含封面元数据。
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelExportService {

    public static final String FORMAT_TXT = "txt";
    public static final String FORMAT_MD = "md";

    private static final DateTimeFormatter FILE_TS = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    private final NovelProjectMapper projectMapper;
    private final NovelChapterMapper chapterMapper;
    private final NovelChapterVersionMapper chapterVersionMapper;

    /**
     * 导出指定项目为 txt / md。
     *
     * @param projectId  项目 ID
     * @param format     文件格式（"txt" / "md"，大小写不敏感）
     * @param status     章节状态过滤；null = 默认 {@link NovelConstants#STATUS_PUBLISHED}
     * @param volumeIds  卷 ID 过滤；null / 空 = 全部
     */
    @Transactional(readOnly = true)
    public ExportResult exportProject(Long projectId, String format, Integer status, List<Long> volumeIds) {
        if (projectId == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "projectId 必填");
        }
        String fmt = format == null ? FORMAT_TXT : format.toLowerCase();
        if (!FORMAT_TXT.equals(fmt) && !FORMAT_MD.equals(fmt)) {
            throw new BizException(ResultCode.NOVEL_EXPORT_FORMAT_INVALID);
        }
        int targetStatus = status != null ? status : NovelConstants.STATUS_PUBLISHED;

        // 1. 项目元数据
        NovelProjectDO project = projectMapper.selectById(projectId);
        if (project == null) {
            throw new BizException(ResultCode.NOVEL_PROJECT_NOT_FOUND);
        }

        // 2. 章节列表（按 chapterNo ASC）
        LambdaQueryWrapper<NovelChapterDO> q = new LambdaQueryWrapper<NovelChapterDO>()
            .eq(NovelChapterDO::getProjectId, projectId)
            .eq(NovelChapterDO::getStatus, targetStatus)
            .isNotNull(NovelChapterDO::getCurrentVersionId)
            .orderByAsc(NovelChapterDO::getChapterNo);
        if (volumeIds != null && !volumeIds.isEmpty()) {
            q.in(NovelChapterDO::getVolumeId, volumeIds);
        }
        List<NovelChapterDO> chapters = chapterMapper.selectList(q);
        if (chapters.isEmpty()) {
            throw new BizException(ResultCode.NOVEL_EXPORT_NO_CHAPTERS,
                "projectId=" + projectId + " status=" + targetStatus
                    + (volumeIds != null && !volumeIds.isEmpty() ? " volumeIds=" + volumeIds : ""));
        }

        // 3. 批量查 current version（避免 N+1）
        List<Long> versionIds = chapters.stream()
            .map(NovelChapterDO::getCurrentVersionId)
            .collect(Collectors.toList());
        Map<Long, NovelChapterVersionDO> versionMap = chapterVersionMapper.selectBatchIds(versionIds).stream()
            .collect(Collectors.toMap(NovelChapterVersionDO::getId, v -> v, (a, b) -> a));

        // 4. 拼装
        String body = FORMAT_MD.equals(fmt)
            ? renderMarkdown(project, chapters, versionMap)
            : renderPlainText(project, chapters, versionMap);

        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        String filename = buildFilename(project.getTitle(), fmt);
        String contentType = FORMAT_MD.equals(fmt)
            ? "text/markdown;charset=UTF-8"
            : "text/plain;charset=UTF-8";

        log.info("[Export] project={} format={} status={} chapters={} bytes={}",
            projectId, fmt, targetStatus, chapters.size(), bytes.length);

        return new ExportResult(filename, contentType, bytes);
    }

    // ------------------------------------------------------------------
    // 渲染器
    // ------------------------------------------------------------------

    private String renderMarkdown(NovelProjectDO project,
                                  List<NovelChapterDO> chapters,
                                  Map<Long, NovelChapterVersionDO> versionMap) {
        StringBuilder sb = new StringBuilder(64 * 1024);
        sb.append("# ").append(safe(project.getTitle())).append("\n\n");
        sb.append("> 题材：").append(safe(project.getGenre())).append("\n");
        sb.append("> 导出时间：").append(OffsetDateTime.now().format(ISO)).append("\n");
        sb.append("> 章节数：").append(chapters.size()).append("\n");
        sb.append("> 总字数：").append(totalWords(chapters, versionMap)).append("\n\n");
        sb.append("---\n\n");
        for (NovelChapterDO ch : chapters) {
            String content = contentOf(versionMap, ch);
            sb.append("## 第").append(ch.getChapterNo())
              .append("章 ").append(safe(ch.getTitle())).append("\n\n");
            sb.append(content).append("\n\n---\n\n");
        }
        return sb.toString();
    }

    private String renderPlainText(NovelProjectDO project,
                                   List<NovelChapterDO> chapters,
                                   Map<Long, NovelChapterVersionDO> versionMap) {
        StringBuilder sb = new StringBuilder(64 * 1024);
        String title = safe(project.getTitle());
        sb.append(title).append("\n");
        sb.append("=".repeat(Math.max(8, title.length()))).append("\n\n");
        sb.append("题材：").append(safe(project.getGenre())).append("\n");
        sb.append("导出时间：").append(OffsetDateTime.now().format(ISO)).append("\n");
        sb.append("章节数：").append(chapters.size()).append("\n");
        sb.append("总字数：").append(totalWords(chapters, versionMap)).append("\n\n");
        for (NovelChapterDO ch : chapters) {
            String content = contentOf(versionMap, ch);
            sb.append("第").append(ch.getChapterNo())
              .append("章 ").append(safe(ch.getTitle())).append("\n");
            sb.append("-".repeat(24)).append("\n\n");
            sb.append(content).append("\n\n");
        }
        return sb.toString();
    }

    private String contentOf(Map<Long, NovelChapterVersionDO> versionMap, NovelChapterDO ch) {
        NovelChapterVersionDO ver = versionMap.get(ch.getCurrentVersionId());
        return ver != null && ver.getContent() != null ? ver.getContent() : "(内容缺失)";
    }

    private int totalWords(List<NovelChapterDO> chapters, Map<Long, NovelChapterVersionDO> versionMap) {
        return chapters.stream()
            .mapToInt(ch -> {
                NovelChapterVersionDO v = versionMap.get(ch.getCurrentVersionId());
                return v != null && v.getWordCount() != null ? v.getWordCount() : 0;
            })
            .sum();
    }

    private String safe(String s) {
        return s == null ? "" : s;
    }

    /**
     * filename 安全化：保留中英文字母数字 + 短横线 + 下划线，其余替换为 {@code _}。
     */
    private String buildFilename(String title, String ext) {
        String safeTitle = (title == null || title.isBlank() ? "novel" : title)
            .replaceAll("[^\\w\\u4e00-\\u9fa5-]", "_")
            .replaceAll("_+", "_")
            .replaceAll("^_|_$", "");
        if (safeTitle.length() > 64) {
            safeTitle = safeTitle.substring(0, 64);
        }
        return safeTitle + "-" + OffsetDateTime.now().format(FILE_TS) + "." + ext;
    }

    /**
     * 导出结果（内部 record，Controller 转为 ResponseEntity{@code <byte[]>}）。
     */
    public record ExportResult(String filename, String contentType, byte[] bytes) {
        public ExportResult {
            if (filename == null || filename.isBlank()) {
                throw new IllegalArgumentException("filename required");
            }
            if (bytes == null) {
                bytes = new byte[0];
            }
            if (contentType == null) {
                contentType = "application/octet-stream";
            }
            // defensive copy of mutable byte[]
            bytes = bytes.clone();
        }

        public byte[] bytes() {
            return bytes.clone();
        }
    }
}