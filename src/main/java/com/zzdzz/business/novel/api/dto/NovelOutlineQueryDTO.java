package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 大纲查询 DTO（详见 §3.6）。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class NovelOutlineQueryDTO {
    Long projectId;
    String structureType;
    Short status;
    String keyword;
    Long current;
    Long size;
}