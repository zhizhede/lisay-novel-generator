package com.zzdzz.business.novel.audit;

import lombok.Getter;

/**
 * 业务实体类型枚举（{@link AuditEvent#entityType()} 的强类型约束）。
 *
 * <p>目的：<b>编译期保证</b>不可能写错 entityType（如 {@code "novel_project"} 写成
 * {@code "novel_prjoect"}）。String 类型允许任意拼写错误，enum 不允许。
 *
 * <p>Day 2 教训的设计层面修复：之前用 {@code @AuditEvent.entityType() default ""}
 * + {@code AuditEventValidator} 启动时校验，<b>这是防御而非预防</b>。
 * 改成 enum 后，错误在编译期就 fail，根本写不进 commit。
 *
 * <p>Ref: docs/ai-assistant-workflow.md §二、4 类型系统约束。
 */
@Getter
public enum EntityType {

    // novel 业务实体（按 novel_* 表 1:1 对应）
    NOVEL_PROJECT("novel_project"),
    NOVEL_CHARACTER("novel_character"),
    NOVEL_OUTLINE("novel_outline"),
    NOVEL_CHAPTER("novel_chapter"),
    NOVEL_CHAPTER_VERSION("novel_chapter_version"),
    NOVEL_CHAPTER_OUTLINE("novel_chapter_outline"),
    NOVEL_EVENT_LOG("novel_event_log"),

    // 素材模块（P5 接力式生成链路，P0 新增）
    NOVEL_MATERIAL("material"),
    NOVEL_MATERIAL_RELATION("material_relation"),

    // 系统级事件（不绑定具体业务实体）
    SYSTEM("system");

    /** DB 表名（与 {@code @TableName} 一致）。 */
    private final String tableName;

    EntityType(String tableName) {
        this.tableName = tableName;
    }

    /** 根据 DB 表名查 EntityType（找不到返回 SYSTEM 而非 null）。 */
    public static EntityType fromTableName(String tableName) {
        if (tableName == null) return SYSTEM;
        for (EntityType t : values()) {
            if (t.tableName.equalsIgnoreCase(tableName)) return t;
        }
        return SYSTEM;
    }
}