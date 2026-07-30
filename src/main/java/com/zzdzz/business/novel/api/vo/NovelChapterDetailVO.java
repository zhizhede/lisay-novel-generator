package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 章节详情 VO。
 *
 * <p>与 {@link NovelChapterListVO} 区别：
 * <ul>
 *   <li>含 {@code content} 当前激活版本正文（若无激活版本则为 null）</li>
 *   <li>含 {@code createdBy/updatedBy} 审计字段（详情展示用）</li>
 * </ul>
 *
 * <p>content 直接冗余自 {@code novel_chapter.current_version_id → chapter_version.content}，
 * 避免前端再发一次请求。
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class NovelChapterDetailVO implements Serializable {

    Long id;
    Long projectId;
    Long volumeId;
    Long chapterOutlineId;
    Integer chapterNo;
    String title;
    Integer status;
    Integer wordCount;
    Long currentVersionId;
    String currentVersionTag;
    String content;
    String errorMessage;
    Long createdBy;
    Long updatedBy;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}