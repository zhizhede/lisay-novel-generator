package com.zzdzz.ai.controller;

import com.zzdzz.ai.skill.model.SkillResponse;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Skill 调用返回 DTO（HTTP 层）。
 *
 * <p>2026-07-23 增量：增加 traceId / token 字段供前端展示与计费预估。
 */
@Data
@Builder
public class InvokeResponse {
    private boolean success;
    private String content;
    private String usedModel;
    private String skillCode;
    private Integer errorCode;
    private String errorMessage;
    private long latencyMillis;
    private LocalDateTime invokedAt;

    /** 与 AuditLog.traceId 对应，前端可展示给用户排查。 */
    private String traceId;

    /** 估算输入 token。 */
    private Integer promptTokens;

    /** LLM 响应真实 token。 */
    private Integer completionTokens;

    /** 总 token（计费预估）。 */
    private Integer totalTokens;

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
