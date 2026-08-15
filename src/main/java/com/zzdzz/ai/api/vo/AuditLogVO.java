package com.zzdzz.ai.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * AI 审计日志 VO（admin 端 recent / byTrace 用，A1 配套）。
 *
 * <p>字段集与 {@link com.zzdzz.ai.persistence.entity.AuditLogDO} 业务字段对齐：
 * <ul>
 *   <li>保留：id / traceId / skillCode / userId / userType / sessionId /
 *       promptChars / responseChars / promptTokensEst / completionTokens / totalTokens /
 *       modelUsed / latencyMs / success / errorCode / errorMessage / invokedAt</li>
 * </ul>
 *
 * <p>注意：{@code AuditLogDO} <strong>不继承</strong> {@code BaseAuditEntity}（append-only 日志），
 * 故无 audit 字段需要省略。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Value
@Builder(toBuilder = true)
public class AuditLogVO {
    Long id;
    String traceId;
    String skillCode;
    Long userId;
    String userType;
    String sessionId;
    Integer promptChars;
    Integer responseChars;
    Integer promptTokensEst;
    Integer completionTokens;
    Integer totalTokens;
    String modelUsed;
    Integer latencyMs;
    Boolean success;
    Integer errorCode;
    String errorMessage;
    OffsetDateTime invokedAt;
}