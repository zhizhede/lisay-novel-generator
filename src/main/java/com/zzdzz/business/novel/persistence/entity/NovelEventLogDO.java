package com.zzdzz.business.novel.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 业务事件审计日志 DO（与 ai_audit_log 互补，P3-now 2026-07-26 新增）。
 *
 * <p>详见 init-100-novel-tables.sql §⑦ 表定义。
 *
 * <p><b>职责分工</b>：
 * <ul>
 *   <li>{@code ai_audit_log}（P1 已做）：AI 调用层（输入/输出/tokens/错误码），由 SkillEngine AOP 自动写</li>
 *   <li>{@code novel_event_log}（本表）：业务事件流（项目创建/大纲生成/章节发布），由 {@code @AuditEvent} 触发</li>
 * </ul>
 *
 * <p><b>字段说明</b>：
 * <ul>
 *   <li>{@link #eventType}：业务事件类型（{@code PROJECT_CREATED} / {@code CHAPTER_PUBLISHED} 等）</li>
 *   <li>{@link #entityType}：实体类型（{@code novel_project} / {@code novel_chapter} 等）</li>
 *   <li>{@link #entityId}：实体 ID（可空，批量操作时为空）</li>
 *   <li>{@link #actorUserId}：操作人 userId（SYSTEM 事件为空）</li>
 *   <li>{@link #actorUserType}：操作人类型（ADMIN / CLIENT / SYSTEM）</li>
 *   <li>{@link #eventPayload}：事件详情 JSON 字符串（DDL 是 JSONB，Java 用 String 简化）</li>
 *   <li>{@link #remark}：备注（支持 SpEL 拼接的动态文本）</li>
 * </ul>
 *
 * <p><b>存储简化</b>：JSONB 字段在 Java 侧用 {@link String} 存（已 JSON 序列化）。
 * 后续 RAG 阶段会补 {@code JsonbTypeHandler} 自动映射 {@code Map<String, Object>}。
 * 当前 V1 阶段避免引入额外 TypeHandler 复杂度。
 *
 * @see com.zzdzz.business.novel.audit.AuditEvent
 * @see com.zzdzz.business.novel.audit.AuditEventAspect
 */
@Getter
@Setter
@TableName("novel_event_log")
public class NovelEventLogDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 项目 ID（业务侧 §15 V1 必做：所有事件按项目隔离） */
    private Long projectId;

    /** 事件类型（必填） */
    private String eventType;

    /** 实体类型（必填，如 novel_project） */
    private String entityType;

    /** 实体 ID（可空，批量操作时为空） */
    private Long entityId;

    /** 操作人 userId（SYSTEM 事件为空） */
    private Long actorUserId;

    /** 操作人类型（ADMIN / CLIENT / SYSTEM） */
    private String actorUserType;

    /** 事件详情 JSON 字符串（DDL 是 JSONB，Java 侧序列化后存） */
    private String eventPayload;

    /** 备注 */
    private String remark;

    /**
     * traceId（P3-now 2026-08-15 新增）。
     *
     * <p>写入规则（[Q5 重构 2026-08-15] 强制约束）：
     * <ul>
     *   <li>由 {@code AuditEventAspect} 在写库前显式调用 {@code setTraceId(TraceContext.getCurrentTraceId())}</li>
     *   <li><b>禁止</b>走 {@code @TableField(fill = FieldFill.INSERT)} + {@code AuditMetaObjectHandler} 自动填充，
     *       否则 MDC 没值（单元测试 / 非 HTTP 调用）时 setTraceId(null) 会让 FieldFill 强制写 NULL 列，
     *       触发 DB NOT NULL 约束报错</li>
     *   <li>MyBatis-Plus FieldStrategy.NOT_NULL 兜底：
     *       {@code null} 时 SQL 跳过该列，DB DEFAULT ''（空串）兜底</li>
     * </ul>
     *
     * <p>DB schema：{@code trace_id VARCHAR(32) NOT NULL DEFAULT ''}（与 init-100-novel-tables.sql 对齐）
     */
    private String traceId;

    @Override
    public Long getId() {
        return id;
    }
}