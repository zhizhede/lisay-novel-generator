package com.zzdzz.business.novel.common;

/**
 * 小说业务模块全局常量（P3-now 2026-07-26 新增）。
 *
 * <p>与 {@code AiConstants} 平级，模块隔离：
 * <ul>
 *   <li>{@code com.zzdzz.ai.common.AiConstants} ← AI 框架</li>
 *   <li>{@code com.zzdzz.business.novel.common.NovelConstants} ← 小说业务</li>
 * </ul>
 *
 * <p>DO：常量集中维护，避免散落 magic number。
 * <p>DONT：禁止在这里写可被 yml / DB 配置覆盖的值（这类应通过 {@code @ConfigurationProperties} 绑定）。
 *
 * <p>业务侧 §15 V1 必做 6 模块都用到这里的常量。
 */
public final class NovelConstants {

    private NovelConstants() {}

    // ============================================================
    // §1 业务状态机（与 novel_*.status SMALLINT 对齐）
    // ============================================================

    /** 草稿（初始状态，可编辑） */
    public static final short STATUS_DRAFT = 0;

    /** 生成中（AI 正在调用，不可编辑） */
    public static final short STATUS_GENERATING = 1;

    /** 已生成（AI 输出成功，可人工校对） */
    public static final short STATUS_GENERATED = 2;

    /** 已校对（人工审阅通过，未发布） */
    public static final short STATUS_PROOFREAD = 3;

    /** 已发布（最终态，不可直接编辑；需走版本管理） */
    public static final short STATUS_PUBLISHED = 4;

    /** 生成失败（保留生成结果 + errorMessage，可重生成） */
    public static final short STATUS_GENERATION_FAILED = 5;

    // ============================================================
    // §2 业务 Skill code（与 ai_skill_definition.code 对应，seed 阶段填充）
    // ============================================================

    /** 大纲生成（基于项目 + 世界观 + 角色，输出大纲 meta + 卷列表） */
    public static final String SKILL_OUTLINE = "novel.outline.v1";

    /** 细纲生成（基于大纲 + 角色，输出场景级 JSON 细纲） */
    public static final String SKILL_CHAPTER_OUTLINE = "novel.chapter-outline.v1";

    /** 章节正文生成（基于细纲 + 上下文摘要 + 风格，输出 3000-5000 字正文） */
    public static final String SKILL_CHAPTER_GEN = "novel.chapter-gen.v1";

    /** 世界观生成（基于项目题材，输出 7 维度子表内容） */
    public static final String SKILL_WORLDVIEW = "novel.worldview.v1";

    /** 角色生成（基于项目 + 世界观，输出角色卡 4 类型） */
    public static final String SKILL_CHARACTER = "novel.character.v1";

    /** 章节扩写（基于已生成正文，输出扩展版本） */
    public static final String SKILL_CHAPTER_EXTEND = "novel.chapter-extend.v1";

    /** 后记/尾声生成（基于章节正文，输出后记） */
    public static final String SKILL_POSTSCRIPT = "novel.postscript.v1";

    // ============================================================
    // §3 业务事件类型（novel_event_log.event_type）
    // ============================================================

    public static final String EVENT_PROJECT_CREATED = "PROJECT_CREATED";
    public static final String EVENT_PROJECT_UPDATED = "PROJECT_UPDATED";
    public static final String EVENT_PROJECT_DELETED = "PROJECT_DELETED";
    public static final String EVENT_WORLDVIEW_GENERATED = "WORLDVIEW_GENERATED";
    public static final String EVENT_CHARACTER_CREATED = "CHARACTER_CREATED";
    public static final String EVENT_CHARACTER_UPDATED = "CHARACTER_UPDATED";
    public static final String EVENT_CHARACTER_DELETED = "CHARACTER_DELETED";
    public static final String EVENT_OUTLINE_CREATED = "OUTLINE_CREATED";
    public static final String EVENT_OUTLINE_UPDATED = "OUTLINE_UPDATED";
    public static final String EVENT_OUTLINE_DELETED = "OUTLINE_DELETED";
    public static final String EVENT_OUTLINE_GENERATED = "OUTLINE_GENERATED";
    public static final String EVENT_CHAPTER_OUTLINE_GENERATED = "CHAPTER_OUTLINE_GENERATED";
    public static final String EVENT_CHAPTER_GENERATED = "CHAPTER_GENERATED";
    public static final String EVENT_CHAPTER_VERSION_CREATED = "CHAPTER_VERSION_CREATED";
    public static final String EVENT_CHAPTER_VERSION_ROLLED_BACK = "CHAPTER_VERSION_ROLLED_BACK";
    public static final String EVENT_CHAPTER_PUBLISHED = "CHAPTER_PUBLISHED";

    // ============================================================
    // §4 业务 module namespace（前端路由 / 日志 tag / 权限码段位）
    // ============================================================

    /** 权限码段位（业务侧 6xx 系列，详见 init-110-novel-permissions.sql） */
    public static final String PERMISSION_PREFIX = "novel.";

    /** 日志 tag（logback / elk 分类用） */
    public static final String LOG_TAG = "novel-business";

    // ============================================================
    // §5 业务默认值
    // ============================================================

    /** 章节默认目标字数（V1 简单做：单块生成） */
    public static final int DEFAULT_CHAPTER_TARGET_WORDS = 4000;

    /** 大纲默认总章节数（业务侧 §3 ④ 树形大纲） */
    public static final int DEFAULT_TOTAL_CHAPTERS = 12;

    /** 大纲默认卷数 */
    public static final int DEFAULT_TOTAL_VOLUMES = 3;

    /** 默认版本号标签（章节快照首次保存） */
    public static final String DEFAULT_VERSION_TAG = "v1";

    /** 上下文摘要压缩：摘要保留章节数（L3 长程记忆） */
    public static final int SUMMARY_LONG_TERM_CHAPTERS = 3;
}