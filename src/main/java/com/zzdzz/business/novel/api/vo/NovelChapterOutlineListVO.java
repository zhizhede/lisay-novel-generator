package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 细纲列表 VO（精简字段）。
 *
 * @author novel-generator
 * @since P2 Day 1 (2026-08-13)
 */
@Value
@Builder(toBuilder = true)
public class NovelChapterOutlineListVO {
    Long id;
    Long projectId;
    Long outlineId;
    Long volumeId;
    Integer chapterNo;
    String title;
    String emotionArc;
    Integer wordCountTarget;
    String versionTag;
    Short status;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}