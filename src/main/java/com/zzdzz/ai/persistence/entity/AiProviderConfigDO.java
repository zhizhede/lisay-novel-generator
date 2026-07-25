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
 *   scopeType / ownerUserId /
 *   createTime / updateTime / deleted / createdBy / updatedBy
 * </pre>
 *
 * <p>P2-now 扩展（2026-07-26）：新增 {@code scopeType} / {@code ownerUserId}
 * 用于支持「用户级私有 Provider」，详见 {@code init-71-ai-user-scope.sql}。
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
    private Integer status;

    private String remark;

    // ──────── P2-now 用户级隔离字段（2026-07-26 新增）────────
    // scopeType：0=全局（GLOBAL） 1=用户私有（USER），见 ModelScope
    // ownerUserId：GLOBAL 固定 0；USER=sys_client_user.id
    // DB 列：init-71-ai-user-scope.sql
    // 枚举映射：com.zzdzz.ai.common.ModelScope

    private Integer scopeType;
    private Long ownerUserId;
}