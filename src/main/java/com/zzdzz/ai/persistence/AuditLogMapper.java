package com.zzdzz.ai.persistence;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * ai_audit_log Mapper。
 *
 * <p>用自定义 {@code @Insert} 避开 BaseMapper 默认 update 时 JSONB 的坑
 * （本表无 JSONB，沿用 BaseMapper 也可，但显式 SQL 更清晰）。
 *
 * @author novel-generator-ai
 */
@Mapper
public interface AuditLogMapper extends BaseMapper<AuditLog> {

    /**
     * 写入单条审计（按字段命名映射，避免 BaseMapper 反射字段顺序问题）。
     *
     * @return 影响行数
     */
    @Insert("""
            INSERT INTO ai_audit_log (
                trace_id, skill_code, user_id, user_type, session_id,
                prompt_chars, response_chars,
                prompt_tokens_est, completion_tokens, total_tokens,
                model_used, latency_ms,
                success, error_code, error_message, invoked_at
            ) VALUES (
                #{traceId}, #{skillCode}, #{userId}, #{userType}, #{sessionId},
                #{promptChars}, #{responseChars},
                #{promptTokensEst}, #{completionTokens}, #{totalTokens},
                #{modelUsed}, #{latencyMs},
                #{success}, #{errorCode}, #{errorMessage}, #{invokedAt}
            )
            """)
    int insertAudit(AuditLog log);

    /**
     * 按 traceId 查（调试用，多条可能是子 Tool 调用，P1 主要用 1 条）。
     */
    @Select("""
            SELECT * FROM ai_audit_log
             WHERE trace_id = #{traceId}
             ORDER BY id ASC
            """)
    List<AuditLog> selectByTraceId(@Param("traceId") String traceId);

    /**
     * 按 skillCode 查最近 N 条（Admin 频次分析用）。
     */
    @Select("""
            SELECT * FROM ai_audit_log
             WHERE skill_code = #{skillCode}
             ORDER BY invoked_at DESC
             LIMIT #{limit}
            """)
    List<AuditLog> selectRecentBySkill(@Param("skillCode") String skillCode,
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
