package com.zzdzz.ai.persistence;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.OffsetDateTime;

/**
 * ai_audit_log 表 PO（审计 + Token 计量，二合一）。
 *
 * <p>每次 SkillEngine.invoke() 完成后写一条记录（含成功 + 失败）。
 *
 * <p>关键字段：
 * <ul>
 *   <li>{@code traceId} ── MDC 中的 traceId，跨日志串联</li>
 *   <li>{@code promptTokensEst} ── TokenEstimator 估算值</li>
 *   <li>{@code completionTokens} ── LLM 响应真实 token（LlmChatResult）</li>
 *   <li>{@code totalTokens} ── 计费字段（P2 启用）</li>
 *   <li>{@code success / errorCode} ── 成功 / 失败的业务码</li>
 * </ul>
 *
 * @author novel-generator-ai
 * @since P1 增量（2026-07-23）
 */
@Data
@TableName("ai_audit_log")
public class AuditLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** MDC traceId（贯穿一次调用的所有日志）。 */
    private String traceId;

    /** Skill code（如 novel.outline）。 */
    private String skillCode;

    /** 调用方用户 ID（来自 InvokeRequest.userId）。 */
    private Long userId;

    /** 用户类型：ADMIN / CLIENT。 */
    private String userType;

    /** 会话 ID（预留 P2 多轮会话）。 */
    private String sessionId;

    /** 用户输入字符数。 */
    private Integer promptChars;

    /** LLM 响应字符数。 */
    private Integer responseChars;

    /** 估算输入 token（TokenEstimator）。 */
    private Integer promptTokensEst;

    /** LLM 响应真实 token。 */
    private Integer completionTokens;

    /** 总 token（计费核心字段）。 */
    private Integer totalTokens;

    /** 实际使用的模型 code。 */
    private String modelUsed;

    /** 总耗时 ms。 */
    private Integer latencyMs;

    /** true=成功 / false=失败。 */
    private Boolean success;

    /** 失败时的 ResultCode.code。 */
    private Integer errorCode;

    /** 失败时的错误信息（截断 512 字符）。 */
    private String errorMessage;

    /** 调用时间。 */
    private OffsetDateTime invokedAt;
}
