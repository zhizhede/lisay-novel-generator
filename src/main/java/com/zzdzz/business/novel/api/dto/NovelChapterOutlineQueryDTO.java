package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 细纲查询 DTO（详见 §3.6）。
 *
 * @author novel-generator
 * @since P2 Day 1 (2026-08-13)
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class NovelChapterOutlineQueryDTO {
    Long projectId;
    Long outlineId;
    Long volumeId;
    Short status;
    String keyword;
    Long current;
    Long size;
}