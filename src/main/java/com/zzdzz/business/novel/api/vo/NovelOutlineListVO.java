package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 大纲列表 VO（精简字段）。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
public class NovelOutlineListVO {
    Long id;
    Long projectId;
    String title;
    /** 结构类型：tree=卷→章 / flat=平铺 */
    String structureType;
    Integer totalChapters;
    Integer totalVolumes;
    String versionTag;
    Short status;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}