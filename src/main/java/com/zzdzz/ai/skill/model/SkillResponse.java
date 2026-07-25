package com.zzdzz.ai.skill.model;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * Skill 调用响应（统一出参）。
 *
 * <p>success=false 时，errorCode + errorMessage 必有，content 可空。
 *
 * <p>新增字段（2026-07-23 P1 增量）：
 * <ul>
 *   <li>{@code traceId} ── 串联所有日志与审计行</li>
 *   <li>{@code promptTokens} ── 估算输入 token</li>
 *   <li>{@code completionTokens} ── LLM 响应真实 token</li>
 *   <li>{@code totalTokens} ── 计费用总 token</li>
 * </ul>
 */
@Value
@Builder(toBuilder = true)
public class SkillResponse {

    /** 调用是否成功（业务语义） */
    boolean success;

    /** Skill code（始终返回，便于审计） */
    String skillCode;

    /** 实际使用的模型 code（重试后可能与初始 request 不同） */
    String usedModel;

    /** LLM 响应文本（成功时为生成内容） */
    String content;

    /** 失败时的业务错误码（ResultCode.code） */
    Integer errorCode;

    /** 失败时的错误信息 */
    String errorMessage;

    /** 耗时 ms */
    long latencyMillis;

    /** 调用时间 */
    OffsetDateTime invokedAt;

    /** MDC traceId（贯穿一次调用） */
    String traceId;

    /** 估算输入 token */
    Integer promptTokens;

    /** LLM 响应真实 token */
    Integer completionTokens;

    /** 总 token（计费基础） */
    Integer totalTokens;
}
