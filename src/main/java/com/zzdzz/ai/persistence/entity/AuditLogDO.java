package com.zzdzz.ai.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * AI Skill 执行审计日志 DO（对应 {@code ai_audit_log} 表，P1 增量）。
 *
 * <p><b>特殊表：不继承 {@link com.zzdzz.common.persistence.entity.BaseAuditEntity}</b>。
 * 原因：本表是 append-only 审计日志——
 * <ul>
 *   <li>不存在 {@code update_time} / {@code deleted} / {@code updated_by} 语义（写入后不再修改）</li>
 *   <li>{@code invokedAt} 是业务字段（业务方需要查询"什么时候调用的"），不是审计字段</li>
 *   <li>{@code success} + {@code errorCode} 是业务结果，与基类的 {@code createdBy/updatedBy} 无对应关系</li>
 * </ul>
 *
 * <p>字段集与 {@link com.zzdzz.ai.persistence.mapper.AuditLogMapper#insertAudit} 的 SQL 列名
 * 一一对应，便于 MyBatis-Plus 自动按字段名映射。
 *
 * <p>类名带 {@code DO} 后缀（Data Object，阿里 Java 开发手册规范）。
 *
 * @author lisay-govel-generator-ai
 * @since P1 增量（2026-07-23）
 */
@Getter
@Setter
@TableName("ai_audit_log")
public class AuditLogDO {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** MDC traceId（贯穿一次调用的所有日志）。 */
    private String traceId;

    /** Skill code（如 novel.outline）。 */
    private String skillCode;

    /** 调用方用户 ID（来自 InvokeRequest.userId）。 */
    private Long userId;

    /** 匿名设备身份（前端 localStorage 持久化 UUID，user_id 为空时填写）。 */
    private String guestId;

    /** 用户类型：ADMIN / CLIENT / ANON。 */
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