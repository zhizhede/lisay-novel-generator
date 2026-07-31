package com.zzdzz.business.novel.service.generation;

import lombok.Builder;
import lombok.Value;

/**
 * 章节生成上下文（AI prompt vars 的载体）。
 *
 * <p>由 {@link ChapterGenContextLoader} 组装，包含 prompt 模板所需全部字段。
 * Service 只需把 record 转成 {@code Map<String, Object>} 传给 SkillEngine 即可。
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Value
@Builder(toBuilder = true)
public class ChapterGenContext {

    // === 项目层 ===
    String projectTitle;
    String genre;
    String projectDescription;

    // === 大纲层 ===
    String outlineTitle;
    String outlineSummary;

    // === 章节细纲层 ===
    Integer chapterNo;
    String chapterTitle;
    String chapterSummary;
    String conflict;
    String emotionArc;
    /** keyScenes JSON 字符串 */
    String keyScenes;
    String povCharacterName;

    // === 角色层（多角色用 ", " 分隔的字符串） ===
    String characters;

    // === 前章衔接 ===
    String previousChapterEnding;
    /** 细纲生成专用：前章摘要 */
    String previousChapterSummary;

    // === 用户输入 ===
    String userInput;

    // === 字数控制 ===
    Integer wordCountTarget;
    Integer wordCountMin;
}