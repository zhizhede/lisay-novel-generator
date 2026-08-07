package com.zzdzz.business.novel.api.dto;

import com.zzdzz.business.novel.persistence.entity.NovelParseJobDO;
import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 小说解析 - 任务详情 DTO。
 *
 * <p>详情页用：含 job 主信息 + 章节列表 + 人物列表（按需懒加载）。</p>
 *
 * <p><b>复杂 DTO 规范</b>（§3.6）：用于详情展示场景，由 Service 做 Entity → DTO 投影，
 * Mapper 不直接返回。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Value
@Builder(toBuilder = true)
public class ParseJobDetailDTO {

    /** job 主信息 */
    JobInfo job;

    /** 章节列表（懒加载：仅在详情页请求时填充） */
    List<ChapterInfo> chapters;

    /** 人物列表（懒加载） */
    List<CharacterInfo> characters;

    /** 当前进度（0-100） */
    Short progress;

    /** 当前阶段 */
    String currentStage;

    /** 当前章节序号（断点续传用） */
    Integer currentChapterIndex;

    @Value
    @Builder(toBuilder = true)
    public static class JobInfo {
        Long id;
        Long projectId;
        String fileName;
        Long fileSize;
        String fileEncoding;
        Integer totalChapters;
        Integer totalCharacters;
        String stage;
        Short status;
        OffsetDateTime startTime;
        OffsetDateTime endTime;
        String errorCode;
        String errorMessage;
        OffsetDateTime reviewDeadline;
    }

    @Value
    @Builder(toBuilder = true)
    public static class ChapterInfo {
        Long id;
        Integer chapterIndex;
        String chapterTitle;
        Integer charCount;
        Short outlineStatus;
        String outlineContent;
        Long outlineId;
        Short reviewStatus;
    }

    @Value
    @Builder(toBuilder = true)
    public static class CharacterInfo {
        Long id;
        String characterName;
        Short importance;
        Short isProtagonist;
        Integer appearances;
        String description;
        Long materialId;
    }

    /**
     * 从 {@link NovelParseJobDO} 投影 JobInfo。
     */
    public static JobInfo fromJob(NovelParseJobDO job) {
        if (job == null) return null;
        return JobInfo.builder()
                .id(job.getId())
                .projectId(job.getProjectId())
                .fileName(job.getFileName())
                .fileSize(job.getFileSize())
                .fileEncoding(job.getFileEncoding())
                .totalChapters(job.getTotalChapters())
                .totalCharacters(job.getTotalCharacters())
                .stage(job.getStage())
                .status(job.getStatus())
                .startTime(job.getStartTime())
                .endTime(job.getEndTime())
                .errorCode(job.getErrorCode())
                .errorMessage(job.getErrorMessage())
                .build();
    }
}