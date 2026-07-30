package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 章节列表 VO（按 chapterNo 升序）。
 *
 * <p>章节状态映射见 {@code NovelConstants.ChapterStatus}：
 * 0=草稿 / 1=生成中 / 2=已生成 / 3=已校对 / 4=已发布 / 5=生成失败。
 *
 * <p>字段命名按 §3.6 详情展示规范：currentVersionId / currentVersionTag 是冗余展示字段
 * （导出/列表都需要），不依赖 JOIN。
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class NovelChapterListVO implements Serializable {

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
    String errorMessage;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}