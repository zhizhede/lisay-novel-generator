package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 章节版本列表 VO。
 *
 * <p>版本状态映射见 {@code NovelConstants.ChapterVersionStatus}：
 * 0=快照 / 1=已应用 / 2=已废弃。
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class NovelChapterVersionListVO implements Serializable {

    Long id;
    Long chapterId;
    String versionTag;
    Integer wordCount;
    Integer isUserEdited;
    String modelCode;
    Integer status;
    OffsetDateTime createTime;
}