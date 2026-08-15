package com.zzdzz.ai.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * AI Skill 定义详情 VO（admin 端 getByCode 用，A1 配套）。
 *
 * <p>字段集与 {@link com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO} 业务字段对齐：
 * <ul>
 *   <li>保留：id / code / name / description / systemPrompt / enableRag / allowToolCodes /
 *       maxToolLoop / status / cacheVersion / createTime / updateTime</li>
 *   <li>省略：ragConfig / modelConstraint / llmParams（详情才用 JSONB 大字段）
 *       / deleted / version / createdBy / updatedBy（audit 元数据不进 VO）</li>
 * </ul>
 *
 * <p>{@code ragConfig} / {@code modelConstraint} / {@code llmParams} 是 JSONB 大字段，
 * 若 admin 端需要详情展示，应新增 {@code AiSkillDefinitionDetailVO}（在 2B 阶段按需补）。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Value
@Builder(toBuilder = true)
public class AiSkillDefinitionVO {
    Long id;
    String code;
    String name;
    String description;
    String systemPrompt;
    Boolean enableRag;
    List<String> allowToolCodes;
    Integer maxToolLoop;
    Short status;
    Integer cacheVersion;
    OffsetDateTime createTime;
    OffsetDateTime updateTime;
}