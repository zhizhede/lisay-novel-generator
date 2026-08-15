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
    public static final String EVENT_CHAPTER_OUTLINE_CREATED = "CHAPTER_OUTLINE_CREATED";
    public static final String EVENT_CHAPTER_OUTLINE_UPDATED = "CHAPTER_OUTLINE_UPDATED";
    public static final String EVENT_CHAPTER_OUTLINE_DELETED = "CHAPTER_OUTLINE_DELETED";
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

    // ============================================================
    // §6 SPI L4 素材上下文常量（小说"接力式"生成链路 · P0 业务侧）
    // ============================================================

    /** SPI L1 ~ L4 上下文总 token 预算（8000 不变） */
    public static final int SPI_CONTEXT_TOTAL_BUDGET = 8000;

    /** SPI L1 主角色 token 预算（章节生成主轴，3500 → 3000 借 500 给 L4） */
    public static final int SPI_L1_MAIN_CHARACTER_BUDGET = 3000;

    /** SPI L2 配角 token 预算（固定 2500） */
    public static final int SPI_L2_SUPPORT_CHARACTER_BUDGET = 2500;

    /** SPI L3 长程记忆 token 预算（固定 1500） */
    public static final int SPI_L3_MEMORY_BUDGET = 1500;

    /** SPI L4 素材上下文 token 预算（500，从 L1 借） */
    public static final int SPI_L4_MATERIAL_BUDGET = 500;

    /** 写作禁令 token 预算（500，硬性不可压缩） */
    public static final int WRITING_RESTRICTION_BUDGET = 500;

    /** SPI L4 单次拉取素材上限（按 sort_order ASC 取前 N 条） */
    public static final int MATERIALS_TOP_N = 10;

    /** CHARACTER 类型渲染上限（4 层结构卡 ~1200 字） */
    public static final int MATERIAL_CHAR_CARD_CHARS = 1200;

    /** 非 CHARACTER 类型渲染：summary 上限（100 字） */
    public static final int MATERIAL_OTHER_SUMMARY_CHARS = 100;

    /** 非 CHARACTER 类型渲染：content 截断（500 字） */
    public static final int MATERIAL_OTHER_CONTENT_CHARS = 500;

    // ============================================================
    // §7 素材关联 target_type 枚举（与 material_relation.target_type 对齐）
    // ============================================================

    public static final String TARGET_TYPE_OUTLINE = "OUTLINE";
    public static final String TARGET_TYPE_CHAPTER_OUTLINE = "CHAPTER_OUTLINE";
    public static final String TARGET_TYPE_CHAPTER = "CHAPTER";
    public static final String TARGET_TYPE_VOLUME = "VOLUME"; // P2 预留

    // ============================================================
    // §8 素材关联 role 枚举（与 material_relation.role 对齐）
    // ============================================================

    public static final String RELATION_ROLE_REFERENCE = "REFERENCE";
    public static final String RELATION_ROLE_FORESHADOW = "FORESHADOW";     // P2 扩展
    public static final String RELATION_ROLE_INSPIRATION = "INSPIRATION";   // P2 扩展

    // ============================================================
    // §9 素材关联 source_type 枚举（与 material_relation.source_type 对齐）
    // ============================================================

    /** AI 自动挂载（生成完成时由 MaterialRelationService.attachAllByProject 触发） */
    public static final String SOURCE_TYPE_GENERATED = "GENERATED";

    /** 用户手动挂载（Controller API / 用户 UI 操作） */
    public static final String SOURCE_TYPE_MANUAL = "MANUAL";

    // ============================================================
    // §10 素材类型优先级（SPI L4 渲染排序，权重越大越靠前）
    // ============================================================

    /** CHARACTER 优先级（最高，4 层结构卡渲染） */
    public static final int MATERIAL_TYPE_PRIORITY_CHARACTER = 100;

    /** SCENE 优先级（场景描写，正文生成时优先级次高） */
    public static final int MATERIAL_TYPE_PRIORITY_SCENE = 80;

    /** WORLDVIEW 优先级（世界观设定） */
    public static final int MATERIAL_TYPE_PRIORITY_WORLDVIEW = 70;

    /** ITEM 优先级（道具/物品） */
    public static final int MATERIAL_TYPE_PRIORITY_ITEM = 60;

    /** FORESHADOW 优先级（伏笔，剧情引导） */
    public static final int MATERIAL_TYPE_PRIORITY_FORESHADOW = 50;

    /** EVENT 优先级（事件） */
    public static final int MATERIAL_TYPE_PRIORITY_EVENT = 40;

    /** LOCATION 优先级（地点） */
    public static final int MATERIAL_TYPE_PRIORITY_LOCATION = 30;

    /** 默认素材类型优先级（未识别类型兜底） */
    public static final int MATERIAL_TYPE_PRIORITY_DEFAULT = 0;

    // ============================================================
    // §11 素材关联事件类型（novel_event_log.event_type）
    // ============================================================

    public static final String EVENT_MATERIAL_RELATION_ATTACHED = "MATERIAL_RELATION_ATTACHED";
    public static final String EVENT_MATERIAL_RELATION_DETACHED = "MATERIAL_RELATION_DETACHED";
}