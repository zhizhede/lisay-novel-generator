package com.zzdzz.ai.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.ai.persistence.entity.AuditLogDO;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * {@code ai_audit_log} 表 Mapper。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2，Mapper 落在 {@code <domain>.persistence.mapper}。
 *
 * <p>用自定义 {@code @Insert} 显式列名映射，避免 {@link BaseMapper} 反射字段顺序问题。
 *
 * @author lisay-govel-generator-ai
 */
@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLogDO> {

    /**
     * 写入单条审计（按字段命名映射，避免 BaseMapper 反射字段顺序问题）。
     *
     * @return 影响行数
     */
    @Insert("""
            INSERT INTO ai_audit_log (
                trace_id, skill_code, user_id, guest_id, user_type, session_id,
                prompt_chars, response_chars,
                prompt_tokens_est, completion_tokens, total_tokens,
                model_used, latency_ms,
                success, error_code, error_message, invoked_at
            ) VALUES (
                #{traceId}, #{skillCode}, #{userId}, #{guestId}, #{userType}, #{sessionId},
                #{promptChars}, #{responseChars},
                #{promptTokensEst}, #{completionTokens}, #{totalTokens},
                #{modelUsed}, #{latencyMs},
                #{success}, #{errorCode}, #{errorMessage}, #{invokedAt}
            )
            """)
    int insertAudit(AuditLogDO log);

    /**
     * 按 {@code traceId} 查（调试用，多条可能是子 Tool 调用，P1 主要用 1 条）。
     */
    @Select("""
            SELECT * FROM ai_audit_log
             WHERE trace_id = #{traceId}
             ORDER BY id ASC
            """)
    List<AuditLogDO> selectByTraceId(@Param("traceId") String traceId);

    /**
     * 按 {@code skillCode} 查最近 N 条（Admin 频次分析用）。
     */
    @Select("""
            SELECT * FROM ai_audit_log
             WHERE skill_code = #{skillCode}
             ORDER BY invoked_at DESC
             LIMIT #{limit}
            """)
    List<AuditLogDO> selectRecentBySkill(@Param("skillCode") String skillCode,
                                          @Param("limit") int limit);

    /**
     * 时间区间统计 token 用量（计费基础查询，P2 启用）。
     */
    @Select("""
            SELECT COALESCE(SUM(total_tokens), 0) FROM ai_audit_log
             WHERE invoked_at >= #{from}
               AND invoked_at <  #{to}
               AND success = true
               AND user_id = #{userId}
            """)
    Long sumTokensByUser(@Param("userId") Long userId,
                         @Param("from") OffsetDateTime from,
                         @Param("to") OffsetDateTime to);
}