package com.zzdzz.business.novel.service.generation;

import lombok.Builder;
import lombok.Value;

/**
 * 章节生成上下文（AI prompt vars 的载体 · P4 SPI L1/L2/L3）。
 *
 * <p>P4 升级：从扁平字段扩展为 SPI 三层摘要结构
 * （详见 [`docs/plans/p4-character-template-design.md`](../../../../../../../docs/plans/p4-character-template-design.md)）：
 *
 * <p><b>SPI L1 · 当前章节上下文</b>（必带）：
 * <ul>
 *   <li>{@code chapterOutline}：当前章节细纲（含 conflict/emotionArc/keyScenes）</li>
 *   <li>{@code activeCharacterProfiles}：出场角色 4 层结构 JSON（修复 P3 缺 4 层）</li>
 *   <li>{@code chapterKeywords}：本章关键字</li>
 * </ul>
 *
 * <p><b>SPI L2 · 前 N 章摘要</b>（P4 新增）：
 * <ul>
 *   <li>{@code previousChapterSummaries}：前 3 章关键摘要（剧情连贯）</li>
 *   <li>{@code previousChapterEnding}：前章末尾原文 800 字（细粒度衔接）</li>
 * </ul>
 *
 * <p><b>SPI L3 · 全文宏观设定</b>（P4 新增）：
 * <ul>
 *   <li>{@code macroContext}：项目 + 题材 + 世界观 + 群像关系一句话摘要</li>
 * </ul>
 *
 * <p><b>写作禁令硬约束</b>（P4 D-6 修复 T-2）：
 * <ul>
 *   <li>{@code writingProhibitions}：当前章节出场角色写作禁令合并（去重，5-6 条）</li>
 *   <li>{@code prohibitionCount}：禁令条数（供 Skill template 校验）</li>
 * </ul>
 *
 * <p><b>SPI L4 · 素材上下文</b>（P5 P0 新增）：
 * <ul>
 *   <li>{@code materials}：当前章节关联素材渲染结果（CHARACTER 4 层卡 + 其他类型摘要）</li>
 * </ul>
 *
 * @author P4-novel-team
 * @since P3 Day 3 (2026-08-01)
 * @updated P4 Day 4 (2026-08-02) SPI L1/L2/L3 升级
 * @updated P5 P0 (2026-08-12) SPI L4 素材上下文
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

    // === SPI L1 · 当前章节上下文 ===
    Integer chapterNo;
    String chapterTitle;
    String chapterSummary;
    String conflict;
    String emotionArc;
    /** keyScenes JSON 字符串 */
    String keyScenes;
    String povCharacterName;
    /**
     * P4 L1：出场角色 4 层结构 JSON 字符串（含 characterProfile 完整字段）。
     * <p>格式：每个角色一段 JSON，多角色用 {@code \n\n} 分隔。
     */
    String activeCharacterProfiles;

    // === SPI L2 · 前 N 章摘要（P4 新增）===
    /** 前 3 章关键摘要（剧情连贯用） */
    String previousChapterSummaries;
    /** 前章末尾原文 800 字（细粒度衔接用，兼容 P3） */
    String previousChapterEnding;
    /** 细纲生成专用：前章摘要（单章） */
    String previousChapterSummary;

    // === SPI L3 · 全文宏观设定（P4 新增）===
    /**
     * 项目 + 题材 + 世界观 + 群像关系一句话摘要。
     * <p>格式示例："{项目}（{genre}）核心一句话：{summary} | 世界观：{world summary} | 主角：{protagonist}，对手：{antagonist}"
     */
    String macroContext;

    // === 写作禁令硬约束（P4 D-6 · 修复 T-2）===
    /**
     * 当前章节出场角色写作禁令合并（去重）。
     * <p>格式：换行分隔的 5-6 条禁令字符串。
     */
    String writingProhibitions;
    /** 禁令条数（供 Skill template 校验 min=5 max=6） */
    Integer prohibitionCount;

    // === SPI L4 · 素材上下文（P5 P0 新增）===
    /**
     * 当前章节关联素材渲染结果（含直接挂载 + 沿细纲继承 + 沿大纲继承）。
     * <p>CHARACTER 类型渲染 4 层结构卡，其他类型渲染"标题 + summary(100) + content(500 截断)"。
     * <p>格式：Markdown 字符串，多素材用 {@code \n\n---\n\n} 分隔。
     * <p>总字数控制在 2000 字（≈ 500 token，从 L1 借）。
     */
    String materials;

    // === 用户输入 ===
    String userInput;

    // === 字数控制 ===
    Integer wordCountTarget;
    Integer wordCountMin;
}