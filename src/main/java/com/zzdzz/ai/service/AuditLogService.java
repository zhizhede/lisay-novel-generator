package com.zzdzz.ai.service;

import com.zzdzz.ai.api.vo.AuditLogVO;
import com.zzdzz.ai.persistence.entity.AuditLogDO;
import com.zzdzz.ai.persistence.mapper.AuditLogMapper;
import com.zzdzz.ai.service.converter.AuditLogConverter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * AI 审计日志 Service。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2，Service 落在 {@code <domain>.service}。
 *
 * <p>设计要点：
 * <ul>
 *   <li>写入失败不影响主调用（catch + log，不抛异常）</li>
 *   <li>DB 故障降级（不影响 Skill 业务）</li>
 *   <li>P2 可异步化（当前同步写，~5ms 开销可接受）</li>
 * </ul>
 *
 * @author lisay-govel-generator-ai
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogService {

    private final AuditLogMapper mapper;
    private final AuditLogConverter converter;   // A1 配套

    /**
     * 写入单条审计（吞掉异常，保证不阻塞主流程）。
     *
     * @return 是否写入成功
     */
    public boolean saveQuietly(AuditLogDO entity) {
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

    /** 按 {@code traceId} 查（调试用）。 */
    public List<AuditLogDO> findByTraceId(String traceId) {
        if (traceId == null || traceId.isBlank()) {
            return List.of();
        }
        return mapper.selectByTraceId(traceId);
    }

    /**
     * 按 {@code traceId} 查返回 VO（admin byTrace 用，A1 配套）。
     * findByTraceId 仍返回 DO（供内部调试用）。
     */
    public List<AuditLogVO> findByTraceIdAsVO(String traceId) {
        return converter.toListVO(findByTraceId(traceId));
    }

    /** 按 {@code skillCode} 查最近 N 条。 */
    public List<AuditLogDO> findRecentBySkill(String skillCode, int limit) {
        if (skillCode == null || skillCode.isBlank()) {
            return List.of();
        }
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return mapper.selectRecentBySkill(skillCode, safeLimit);
    }

    /**
     * 按 {@code skillCode} 查最近 N 条返回 VO（admin recent 用，A1 配套）。
     * findRecentBySkill 仍返回 DO（供内部业务用）。
     */
    public List<AuditLogVO> findRecentBySkillAsVO(String skillCode, int limit) {
        return converter.toListVO(findRecentBySkill(skillCode, limit));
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