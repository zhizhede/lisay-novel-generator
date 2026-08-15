package com.zzdzz.business.novel.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zzdzz.business.novel.persistence.entity.NovelEventLogDO;
import com.zzdzz.business.novel.persistence.mapper.NovelEventLogMapper;
import com.zzdzz.common.context.TraceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * 业务事件审计日志 Service（P3-now 2026-07-26 新增）。
 *
 * <p>职责：写入 {@code novel_event_log}，由 {@link com.zzdzz.business.novel.audit.AuditEventAspect} 调用。
 *
 * <p><b>写入失败策略</b>：本方法抛异常由切面统一捕获，业务层不会因审计失败而中断。
 *
 * <p><b>查询方法</b>：V1 阶段仅暴露按项目查询（管理后台用），V2 报表功能再扩展。
 *
 * @see com.zzdzz.business.novel.audit.AuditEvent
 * @see com.zzdzz.business.novel.audit.AuditEventAspect
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NovelEventLogService {

    private final NovelEventLogMapper eventLogMapper;
    private final ObjectMapper objectMapper;

    /**
     * 记录业务事件（切面调用主入口）。
     *
     * @param eventType     事件类型（必填）
     * @param entityType    实体类型（必填）
     * @param entityId      实体 ID（可空）
     * @param projectId     项目 ID（可空，按项目隔离的场景必填）
     * @param actorUserId   操作人 userId
     * @param actorUserType 操作人类型
     * @param payload       事件详情（可为 null，内部 JSON 序列化）
     * @param remark        备注
     */
    /**
     * 记录业务事件（切面调用主入口）。
     *
     * <p><b>关键设计</b>：{@code propagation = REQUIRES_NEW} 让 audit log 在独立事务里提交，
     * 即使调用方事务 rollback，audit log 也已持久化（或独立失败）。
     * <p>同时避免 audit log INSERT 失败导致调用方事务被 rollback（详见 Day 0 教训）。
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String eventType,
                       String entityType,
                       Long entityId,
                       Long projectId,
                       Long actorUserId,
                       String actorUserType,
                       Map<String, Object> payload,
                       String remark) {
        NovelEventLogDO record = new NovelEventLogDO();
        record.setEventType(eventType);
        record.setEntityType(entityType);
        record.setEntityId(entityId);
        record.setProjectId(projectId);
        record.setActorUserId(actorUserId);
        record.setActorUserType(actorUserType);
        record.setRemark(truncate(remark, 500));
        record.setEventPayload(serializePayload(payload));
        // [P3-now 2026-08-15 Q6 重构] 从 MDC 拿 traceId 写入业务事件，与 ai_audit_log 串联
        //   MDC 没值时 setTraceId(null) → MyBatis-Plus NOT_NULL 策略跳过该列 → DB DEFAULT '' 兜底
        record.setTraceId(TraceContext.getCurrentTraceId());

        try {
            eventLogMapper.insert(record);
        } catch (Exception e) {
            // 写入失败仅日志记录，不向上抛（切面会兜底）
            log.error("[NovelEventLog] 写入失败 eventType={} entityType={}:{}",
                    eventType, entityType, entityId, e);
            throw e; // 让切面捕获并 log.error
        }
    }

    /**
     * 按项目 ID 查询事件日志（分页参数由调用方控制）。
     *
     * <p>V1 阶段仅提供基础查询，按时间倒序。
     */
    public java.util.List<NovelEventLogDO> findByProjectId(Long projectId, int limit) {
        return eventLogMapper.selectList(
                new QueryWrapper<NovelEventLogDO>()
                        .eq("project_id", projectId)
                        .orderByDesc("create_time")
                        .last("LIMIT " + Math.min(limit, 1000))
        );
    }

    /**
     * 序列化 payload（JSON 字符串 → 写 JSONB 字段）。
     *
     * <p>失败时降级为 toString，避免阻塞业务。
     */
    private String serializePayload(Map<String, Object> payload) {
        if (payload == null || payload.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            log.debug("[NovelEventLog] payload 序列化失败，降级 toString", e);
            return payload.toString();
        }
    }

    /** 截断备注（避免超长字段） */
    private static String truncate(String s, int maxLen) {
        if (s == null) return null;
        return s.length() <= maxLen ? s : s.substring(0, maxLen) + "...";
    }
}