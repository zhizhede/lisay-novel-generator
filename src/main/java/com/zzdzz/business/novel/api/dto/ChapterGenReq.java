package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

/**
 * 章节生成请求 DTO（详见 §3.6）。
 *
 * <p>V1：仅 chapterId + userInput（用户可选反馈）
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class ChapterGenReq {
    /** 目标章节 ID（必填） */
    Long chapterId;
    /** 用户额外指令（可空；如"更血腥一些"） */
    String userInput;
}