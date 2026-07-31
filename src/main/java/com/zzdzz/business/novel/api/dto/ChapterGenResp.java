package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 章节生成响应 DTO（详见 §3.6）。
 *
 * <p>返回新版本快照的核心信息：versionId / versionTag / content / wordCount。
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
public class ChapterGenResp {
    /** 章节 ID */
    Long chapterId;
    /** 新版本快照 ID */
    Long versionId;
    /** 版本标签（如 "v1"） */
    String versionTag;
    /** 正文内容 */
    String content;
    /** 字数 */
    Integer wordCount;
    /** 章节状态（0=草稿 / 1=生成中 / 2=已生成 / 5=失败） */
    Integer status;
    /** AI 模型 code */
    String modelCode;
    /** 生成耗时（ms） */
    Long costMillis;
    /** 生成完成时间 */
    OffsetDateTime createTime;
}