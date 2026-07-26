package com.zzdzz.ai.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.util.Collections;
import java.util.List;

/**
 * AI Skill 定义实体（对应 {@code ai_skill_definition} 表）。
 *
 * <p>字段顺序与 {@code init-2-初始化AI配置.sql §九} DDL 完全一致：
 * <pre>
 *   id / code / name / description / systemPrompt /
 *   enableRag / ragConfig / allowToolCodes /
 *   modelConstraint / llmParams /
 *   maxToolLoop / status / version /
 *   createTime / updateTime / deleted / createdBy / updatedBy
 * </pre>
 *
 * <p>5 个公共字段由 {@link BaseAuditEntity} 承载，本类不重复声明。
 *
 * <p>类名带 {@code DO} 后缀（Data Object，阿里 Java 开发手册规范）。
 *
 * <p>DO：贫血模型，业务判定放 Service / {@link com.zzdzz.ai.skill.model.SkillDefinition} 值对象。
 * <p>DONT：禁止在 Entity 上写业务方法（如 {@code isEnabled()}）。
 *
 * @see com.zzdzz.ai.skill.model.SkillDefinition 业务不可变值对象
 */
@Getter
@Setter
@TableName(value = "ai_skill_definition", autoResultMap = true)
public class AiSkillDefinitionDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String code;
    private String name;
    private String description;
    private String systemPrompt;

    /** 对应 DDL：{@code enable_rag BOOLEAN} */
    private Boolean enableRag;

    /** 对应 DDL：{@code rag_config JSONB}（P3 真正用） */
    @TableField(typeHandler = JacksonTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private List<?> ragConfig;

    /** 对应 DDL：{@code allow_tool_codes JSONB} */
    @TableField(typeHandler = JacksonTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private List<String> allowToolCodes;

    /** 对应 DDL：{@code model_constraint JSONB}（P2 真正用） */
    @TableField(typeHandler = JacksonTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private List<?> modelConstraint;

    /** 对应 DDL：{@code llm_params JSONB} */
    @TableField(typeHandler = JacksonTypeHandler.class, updateStrategy = FieldStrategy.ALWAYS)
    private List<?> llmParams;

    private Integer maxToolLoop;

    /** status 字段不进基类，子类按业务声明（语义：1=启用 0=禁用；与 DB SMALLINT 对齐） */
    private Short status;

    /**
     * Skill 定义缓存版本号（P3-now 2026-07-26 改名，原 {@code version}）。
     * <p>
     * 与 {@link BaseAuditEntity#version}（MP 乐观锁）不同——本字段是<b>业务版本号</b>：
     * Skill JSON 内容变更时 +1，用于：
     * <ul>
     *   <li>SkillRegistryInitializer 热 reload 时检测变更</li>
     *   <li>Redis 缓存 key 版本控制（避免脏读）</li>
     *   <li>运维审计（哪个版本被谁编辑过）</li>
     * </ul>
     * <p>
     * 字段重命名原因（详见 migrate-30-add-version-column.sql）：
     * BaseAuditEntity 6 字段升级时新增乐观锁 {@code version} 字段，
     * 与本业务版本号语义冲突，故统一重命名为 {@code cache_version}。
     */
    @TableField(value = "cache_version")
    private Integer cacheVersion;

    /** 默认空列表，避免 NPE */
    public List<String> getAllowToolCodes() {
        return allowToolCodes == null ? Collections.emptyList() : allowToolCodes;
    }
}