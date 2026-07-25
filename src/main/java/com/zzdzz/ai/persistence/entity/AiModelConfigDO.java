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
 * <p>字段顺序与 {@code init-2-初始化AI配置.sql §九} DDL 完全一致：
 * <pre>
 *   id / modelCode / providerCode / modelType /
 *   maxTokens / priority / temperature / topP / extraParams /
 *   status / isDefault / remark /
 *   createTime / updateTime / deleted / createdBy / updatedBy
 * </pre>
 *
 * <p>说明：{@code extra_params} / {@code temperature} / {@code topP} 字段本类暂不映射（P2.5 真正用）。
 * 写入由 DB DEFAULT 兜底（{@code extra_params DEFAULT '{}'::jsonb}）。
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
    private String providerCode;
    private String modelType;
    private Integer maxTokens;
    private Integer priority;
    private Short status;

    /** 是否默认模型（1=默认 0=非默认）；同一 providerCode 下唯一 */
    private Short isDefault;

    private String remark;
}