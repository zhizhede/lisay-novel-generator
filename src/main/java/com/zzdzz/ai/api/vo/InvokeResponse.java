package com.zzdzz.ai.api.vo;

import com.zzdzz.ai.skill.model.SkillResponse;
import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * Skill 调用返回（HTTP 层）。
 *
 * <p>2026-07-23 增量：增加 traceId / token 字段供前端展示与计费预估。
 */
@Value
@Builder(toBuilder = true)
public class InvokeResponse {
    boolean success;
    String content;
    String usedModel;
    String skillCode;
    Integer errorCode;
    String errorMessage;
    long latencyMillis;
    OffsetDateTime invokedAt;

    /** 与 AuditLog.traceId 对应，前端可展示给用户排查。 */
    String traceId;

    /** 估算输入 token。 */
    Integer promptTokens;

    /** LLM 响应真实 token。 */
    Integer completionTokens;

    /** 总 token（计费预估）。 */
    Integer totalTokens;

    public static InvokeResponse from(SkillResponse r) {
        return InvokeResponse.builder()
                .success(r.isSuccess())
                .content(r.getContent())
                .usedModel(r.getUsedModel())
                .skillCode(r.getSkillCode())
                .errorCode(r.getErrorCode())
                .errorMessage(r.getErrorMessage())
                .latencyMillis(r.getLatencyMillis())
                .invokedAt(r.getInvokedAt())
                .traceId(r.getTraceId())
                .promptTokens(r.getPromptTokens())
                .completionTokens(r.getCompletionTokens())
                .totalTokens(r.getTotalTokens())
                .build();
    }
}