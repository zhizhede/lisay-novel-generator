package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelParseLogDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 解析日志 Mapper（SSE 事件持久化 + 断线重放）。
 *
 * @see NovelParseLogDO
 */
@Mapper
public interface NovelParseLogMapper extends BaseMapper<NovelParseLogDO> {

    /**
     * 查询 jobId 的最大 sequenceNo（用于 sequenceNo 计数器恢复）。
     *
     * @param jobId 解析任务 id
     * @return 最大 sequenceNo（无事件返回 null）
     */
    @Select("SELECT MAX(sequence_no) FROM novel_parse_log "
            + "WHERE job_id = #{jobId} AND deleted = 0")
    Long selectMaxSequenceNo(@Param("jobId") Long jobId);

    /**
     * 查询 jobId 的 sequenceNo &gt; lastSequenceNo 的事件列表（断线重放）。
     *
     * @param jobId          解析任务 id
     * @param lastSequenceNo 客户端最后接收的 sequenceNo（不含）
     * @return 事件列表（按 sequenceNo 升序）
     */
    @Select("SELECT * FROM novel_parse_log "
            + "WHERE job_id = #{jobId} AND sequence_no &gt; #{lastSequenceNo} AND deleted = 0 "
            + "ORDER BY sequence_no ASC")
    List<NovelParseLogDO> selectForReplay(@Param("jobId") Long jobId,
                                            @Param("lastSequenceNo") Long lastSequenceNo);
}