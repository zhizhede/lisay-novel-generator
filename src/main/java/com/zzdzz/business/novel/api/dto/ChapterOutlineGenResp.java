package com.zzdzz.business.novel.api.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 细纲生成响应 DTO（详见 §3.6）。
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
public class ChapterOutlineGenResp {
    /** 细纲 ID */
    Long chapterOutlineId;
    /** 业务版本号（如 "v1"） */
    String versionTag;
    /** 一句话摘要 */
    String summary;
    /** 核心冲突 */
    String conflict;
    /** 情感弧线 */
    String emotionArc;
    /** 关键场景 JSON 字符串 */
    String keyScenes;
    /** 状态（0=草稿 / 1=生成中 / 2=已生成 / 5=失败） */
    Integer status;
    /** AI 模型 code */
    String modelCode;
    /** 生成耗时（ms） */
    Long costMillis;
}