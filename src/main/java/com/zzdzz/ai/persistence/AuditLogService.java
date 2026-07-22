package com.zzdzz.ai.persistence;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 审计日志 Service。
 *
 * <p>设计要点：
 * <ul>
 *   <li>写入失败不影响主调用（catch + log，不抛异常）</li>
 *   <li>DB 故障降级（不影响 Skill 业务）</li>
 *   <li>P2 可异步化（当前同步写，~5ms 开销可接受）</li>
 * </ul>
 *
 * @author novel-generator-ai
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogMapper mapper;

    /**
     * 写入单条审计（吞掉异常，保证不阻塞主流程）。
     *
     * @return 是否写入成功
     */
    public boolean saveQuietly(AuditLog entity) {
        if (entity == null) {
            return false;
        }
        if (entity.getInvokedAt() == null) {
            entity.setInvokedAt(OffsetDateTime.now());
        }
        try {
            int rows = mapper.insertAudit(entity);
            if (rows > 0 && log.isDebugEnabled()) {
                log.debug("[AuditLogService] 写入审计 traceId={} skillCode={} success={}",
                        entity.getTraceId(), entity.getSkillCode(), entity.getSuccess());
            }
            return rows > 0;
        } catch (Exception e) {
            log.error("[AuditLogService] 写入审计失败 traceId={} skillCode={} cause={}",
                    entity.getTraceId(), entity.getSkillCode(), e.getMessage());
            return false;
        }
    }

    /** 按 traceId 查（调试用）。 */
    public List<AuditLog> findByTraceId(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            return List.of();
        }
        return mapper.selectByTraceId(traceId);
    }

    /** 按 skillCode 查最近 N 条。 */
    public List<AuditLog> findRecentBySkill(String skillCode, int limit) {
        if (skillCode == null || skillCode.isBlank()) {
            return List.of();
        }
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return mapper.selectRecentBySkill(skillCode, safeLimit);
    }

    /** 时间区间内某用户成功调用的总 token。 */
    public long sumTokensByUser(Long userId, OffsetDateTime from, OffsetDateTime to) {
        if (userId == null || from == null || to == null) {
            return 0L;
        }
        Long sum = mapper.sumTokensByUser(userId, from, to);
        return sum == null ? 0L : sum;
    }
}
