package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 细纲详情 VO。
 *
 * @author novel-generator
 * @since P2 Day 1 (2026-08-13)
 */
@Value
@Builder(toBuilder = true)
public class NovelChapterOutlineDetailVO {
    Long id;
    Long projectId;
    Long outlineId;
    Long volumeId;
    Integer chapterNo;
    String title;
    String summary;
    String conflict;
    String emotionArc;
    String keyScenes;
    String charactersMentioned;
    Long povCharacterId;
    Integer wordCountTarget;
    String versionTag;
    Short status;
    String errorMessage;
    Long createdBy;
    Long updatedBy;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}