package com.zzdzz.ai.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * AI Provider 配置实体（对应 {@code ai_provider_config} 表）。
 *
 * <p>P2-now：DB 是唯一 source of truth；{@code yml.ai.providers} 已废弃。
 *
 * <p>字段顺序与 {@code init-2-初始化AI配置.sql §九} DDL 完全一致，便于 review 对照：
 * <pre>
 *   id / providerCode / baseUrl / apiKey / defaultModel /
 *   timeoutMillis / status / remark /
 *   createTime / updateTime / deleted / createdBy / updatedBy
 * </pre>
 *
 * <p>5 个公共字段（{@code createTime / updateTime / deleted / createdBy / updatedBy}）
 * 由 {@link BaseAuditEntity} 承载，本类不重复声明。
 *
 * <p>类名带 {@code DO} 后缀（Data Object，阿里 Java 开发手册规范）。
 *
 * @see com.zzdzz.ai.llm.router.ProviderConfig 业务不可变值对象
 */
@Getter
@Setter
@TableName("ai_provider_config")
public class AiProviderConfigDO extends BaseAuditEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String providerCode;
    private String baseUrl;

    /** 敏感凭证（P2.5 加密：KMS / Vault / pgcrypto；当前 P2-now 明文存储） */
    private String apiKey;

    private String defaultModel;
    private Integer timeoutMillis;

    /** status 字段不进基类，子类按业务声明（语义：1=启用 0=禁用） */
    private Short status;

    private String remark;
}