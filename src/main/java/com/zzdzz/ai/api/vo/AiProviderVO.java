package com.zzdzz.ai.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * Provider 配置对外 VO（P2-now 2026-07-26）。
 *
 * <p>按 DEVELOPMENT-STANDARDS §3.2.4 / §3.6：VO 用 {@code @Value + @Builder(toBuilder=true)}，
 * 不可变。
 *
 * <p>apiKey 字段对外一律走 {@link com.zzdzz.ai.internal.util.ApiKeyMasker#mask(String)} 脱敏；
 * 永远不要把明文回给前端。
 */
@Value
@Builder(toBuilder = true)
public class AiProviderVO {

    Long id;
    String providerCode;
    String baseUrl;

    /** 永远脱敏（{@code sk-***xxxx} 或空）。 */
    String apiKey;

    String defaultModel;
    Integer timeoutMillis;
    Integer status;
    String remark;

    /** 隔离范围：0=全局 / 1=用户私有（见 {@link com.zzdzz.ai.common.ModelScope}）。 */
    Integer scopeType;

    /** 归属用户（全局=0；私有=sys_client_user.id）。 */
    Long ownerUserId;

    OffsetDateTime createTime;
    OffsetDateTime updateTime;
    String createdBy;
    String updatedBy;
}