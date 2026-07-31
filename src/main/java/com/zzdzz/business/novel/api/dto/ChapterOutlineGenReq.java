package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 细纲生成请求 DTO（详见 §3.6）。
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class ChapterOutlineGenReq {
    /** 目标细纲 ID（必填） */
    Long chapterOutlineId;
    /** 用户额外指令（可空） */
    String userInput;
}