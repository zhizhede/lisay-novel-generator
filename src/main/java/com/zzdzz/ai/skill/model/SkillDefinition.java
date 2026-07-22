package com.zzdzz.ai.skill.model;

import lombok.Builder;
import lombok.NonNull;
import lombok.Singular;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * AI Skill 业务不可变值对象。
 *
 * <p>由 SkillRegistry 从 AiSkillDefinition Entity 转换而来。构造后字段全部 final，
 * 线程安全，可作为 cache key / HashMap key。
 *
 * <p><b>不可变三铁律</b>（Effective Java 第 17 条 / Item 50）：
 * <ol>
 *   <li>所有字段 private final</li>
 *   <li>无 setter；只能通过 Builder 构造</li>
 *   <li>防御性拷贝所有可变对象（List / Map）</li>
 * </ol>
 */
@Value
@Builder(toBuilder = true)
public class SkillDefinition {

    /** Skill 唯一编码，DB UNIQUE，例如 "novel.chat" */
    @NonNull String code;

    /** 显示名，例如 "小说闲聊" */
    @NonNull String name;

    /** 描述（管理员可见） */
    @NonNull String description;

    /** 系统提示词（含 ${var} 模板占位符） */
    @NonNull String systemPrompt;

    /** 是否启用 RAG（P3 真正用，P1 暂时 false） */
    boolean enableRag;

    /** 允许的工具编码列表（P2 真正用，P1 暂时空） */
    @Singular("allowToolCode")
    List<String> allowToolCodes;

    /** 工具调用最大循环次数（防爆栈） */
    int maxToolLoop;

    /** 状态：ACTIVE / DISABLED / DRAFT */
    @NonNull String status;

    /** 版本号（每次修改 +1，用于缓存失效） */
    int version;

    /** 最后更新时间 */
    OffsetDateTime updatedAt;
}
