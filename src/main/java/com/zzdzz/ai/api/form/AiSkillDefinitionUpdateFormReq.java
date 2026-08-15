package com.zzdzz.ai.api.form;

import lombok.Data;

import java.util.List;

/**
 * AI Skill 定义更新表单（admin 端 update 端点用，A1 深修复）。
 *
 * <p>§3.2.4 红线：Controller 入参必须为 VO / FormReq / QueryDTO / DetailDTO。
 * 本 FormReq 替代之前 Controller 接收 {@code AiSkillDefinitionDO} 的反模式。
 *
 * <p>故意省略的字段：
 * <ul>
 *   <li>{@code code} - 不可改（URL path 决定）</li>
 *   <li>{@code id} / {@code version} - 系统字段</li>
 *   <li>{@code createdBy} / {@code createdTime} / {@code updatedBy} / {@code updateTime} - audit 元数据</li>
 *   <li>{@code ragConfig} / {@code modelConstraint} / {@code llmParams} - JSONB 大字段暂不开放 admin 编辑</li>
 *   <li>{@code cacheVersion} - 由 Service 自动管理（任何 update 应递增缓存版本）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Data
public class AiSkillDefinitionUpdateFormReq {

    String name;
    String description;
    String systemPrompt;
    Boolean enableRag;
    List<String> allowToolCodes;
    Integer maxToolLoop;
    Short status;
}