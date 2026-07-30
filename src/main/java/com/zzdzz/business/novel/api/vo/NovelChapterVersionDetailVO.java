package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;
import lombok.extern.jackson.Jacksonized;

import java.io.Serializable;
import java.time.OffsetDateTime;

/**
 * 章节版本详情 VO。
 *
 * <p>字段说明：
 * <ul>
 *   <li>{@code generationParams} —— JSONB 字符串（V1 直接透传，前端按需解析）</li>
 *   <li>{@code userFeedback} —— 用户对该版本的备注（评审 / 反馈）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Value
@Builder(toBuilder = true)
@Jacksonized
public class NovelChapterVersionDetailVO implements Serializable {

    Long id;
    Long chapterId;
    String versionTag;
    Integer wordCount;
    Integer isUserEdited;
    String modelCode;
    String generationParams;
    String userFeedback;
    Integer status;
    String content;
    Long createdBy;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}