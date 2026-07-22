package com.zzdzz.ai.persistence;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;

/**
 * AI Skill 定义实体（对应 ai_skill_definition 表）。
 *
 * <p>字段顺序与 init.sql DDL 完全一致，便于 review 对照：
 * <pre>
 *   id / code / name / description / systemPrompt /
 *   enableRag / ragConfig / allowToolCodes /
 *   modelConstraint / llmParams /
 *   maxToolLoop / status / version /
 *   createdAt / updatedAt / createdBy / updatedBy
 * </pre>
 *
 * <p>DO：贫血模型，业务判定放 Service / SkillDefinition 值对象。
 * <p>DONT：禁止在 Entity 上写业务方法（如 isEnabled()）。
 *
 * @see com.zzdzz.ai.skill.model.SkillDefinition 业务不可变值对象
 */
@Data
@TableName(value = "ai_skill_definition", autoResultMap = true)
public class AiSkillDefinition {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private String code;
    private String name;
    private String description;
    private String systemPrompt;

    /** 对应 DDL：enable_rag BOOLEAN */
    private Boolean enableRag;

    /** 对应 DDL：rag_config JSONB（P3 真正用）。updateStrategy=IGNORED：更新时不主动写，避免 MyBatis 序列化问题 */
    @TableField(typeHandler = JacksonTypeHandler.class, updateStrategy = FieldStrategy.IGNORED)
    private List<?> ragConfig;

    /** 对应 DDL：allow_tool_codes JSONB */
    @TableField(typeHandler = JacksonTypeHandler.class, updateStrategy = FieldStrategy.IGNORED)
    private List<String> allowToolCodes;

    /** 对应 DDL：model_constraint JSONB（P2 真正用） */
    @TableField(typeHandler = JacksonTypeHandler.class, updateStrategy = FieldStrategy.IGNORED)
    private List<?> modelConstraint;

    /** 对应 DDL：llm_params JSONB */
    @TableField(typeHandler = JacksonTypeHandler.class, updateStrategy = FieldStrategy.IGNORED)
    private List<?> llmParams;

    private Integer maxToolLoop;
    private String status;
    private Integer version;
    private OffsetDateTime createdAt;
    private OffsetDateTime updatedAt;
    private Long createdBy;
    private Long updatedBy;

    /** 默认空列表，避免 NPE */
    public List<String> getAllowToolCodes() {
        return allowToolCodes == null ? Collections.emptyList() : allowToolCodes;
    }
}
