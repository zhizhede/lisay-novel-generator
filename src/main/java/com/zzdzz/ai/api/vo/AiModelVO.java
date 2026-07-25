package com.zzdzz.ai.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * Model 配置对外 VO（P2-now 2026-07-26）。
 *
 * <p>结构遵循 DEVELOPMENT-STANDARDS §3.2.4：{@code @Value + @Builder(toBuilder=true)} 不可变。
 *
 * <p>apiKey 字段返回时一律脱敏（来自所属 Provider）。
 */
@Value
@Builder(toBuilder = true)
public class AiModelVO {

    Long id;
    String modelCode;
    String modelName;
    String providerCode;

    /** modelType 取值：{@code CHAT} / {@code EMBED} / {@code RERANK} / {@code VISION}。 */
    String modelType;

    Integer maxTokens;
    Integer priority;
    Double temperature;
    Double topP;
    Map<String, Object> extraParams;

    Integer status;

    /** 是否全局默认 Model（仅 {@code scope_type=0} 的行可能为 1）。 */
    Boolean isDefault;

    String remark;

    /** 隔离范围：0=全局 / 1=用户私有。 */
    Integer scopeType;
    Long ownerUserId;

    /** 所属 Provider 的 mask apiKey（前端展示用）。 */
    String providerApiKeyMasked;

    OffsetDateTime createTime;
    OffsetDateTime updateTime;
    String createdBy;
    String updatedBy;
}