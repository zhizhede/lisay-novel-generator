package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 角色查询 DTO（详见 §3.6）。
 *
 * <p>支持按 projectId + characterType + status + keyword(name/nickname) 过滤 + 分页。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class NovelCharacterQueryDTO {
    Long projectId;
    Short characterType;
    Short status;
    String keyword;
    Long current;
    Long size;
}