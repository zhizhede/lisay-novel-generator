package com.zzdzz.ai.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * AI Model 配置实体（对应 {@code ai_model_config} 表）。
 *
 * <p>P2-now：DB 是唯一 source of truth；{@code yml.ai.models} 已废弃。
 *
 * <p>字段顺序与 {@code init-70-ai-config-tables.sql} DDL 完全一致：
 * <pre>
 *   id / modelCode / modelName / providerCode / modelType /
 *   extraParams / maxTokens / priority /
 *   status / isDefault / remark /
 *   scopeType / ownerUserId /
 *   createTime / updateTime / deleted / createdBy / updatedBy
 * </pre>
 *
 * <p>{@code extra_params} 是 JSONB，Java 端用 {@code String} 承载，由
 * {@link com.zzdzz.ai.internal.util.JsonHelper} 做序列/反序列化。
 *
 * <p>{@code temperature} / {@code topP} DDL 没有（按 §3.5.5 模板"暂不映射"原则），
 * 本类不写字段。
 *
 * <p>5 个公共字段由 {@link BaseAuditEntity} 承载，本类不重复声明。
 *
 * <p>类名带 {@code DO} 后缀（Data Object，阿里 Java 开发手册规范）。
 *
 * @see com.zzdzz.ai.llm.router.ModelConfig 业务不可变值对象
 */
@Getter
@Setter
@TableName("ai_model_config")
public class AiModelConfigDO extends BaseAuditEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String modelCode;
    private String modelName;
    private String providerCode;
    private String modelType;

    /**
     * DDL JSONB 列（{@code extra_params}），Java 端用 {@code String} 承载。
     * <p>DTO/VO 暴露为 {@code Map<String, Object>} 走 {@link com.zzdzz.ai.internal.util.JsonHelper} 转换。
     */
    private String extraParams;

    private Integer maxTokens;
    private Integer priority;
    private Integer status;

    /** 是否默认模型（1=默认 0=非默认）；DDL 唯一索引 {@code uk_ai_model_default_per_type}。 */
    private Integer isDefault;

    private String remark;

    // ──────── P2-now 用户级隔离字段（2026-07-26 新增）────────
    // 详见 com.zzdzz.ai.common.ModelScope 与 init-71-ai-user-scope.sql

    private Integer scopeType;
    private Long ownerUserId;
}