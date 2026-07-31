package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 大纲详情 VO（含 summary / errorMessage / createdBy / updatedBy）。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
public class NovelOutlineDetailVO {
    Long id;
    Long projectId;
    String title;
    String summary;
    String structureType;
    Integer totalChapters;
    Integer totalVolumes;
    String versionTag;
    /** 大纲状态：0=草稿 1=生成中 2=已生成 3=已校对 4=已发布 5=生成失败 */
    Short status;
    String errorMessage;
    Long createdBy;
    Long updatedBy;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}