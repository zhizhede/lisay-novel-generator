package com.zzdzz.business.novel.service.parser.internal;

import com.zzdzz.business.novel.persistence.entity.NovelParseLogDO;
import com.zzdzz.business.novel.persistence.mapper.NovelParseLogMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 解析事件 sequenceNo 管理器（M2.6）。
 *
 * <h2>职责</h2>
 * <p>保证每个 jobId 内的 sequenceNo 单调递增 + 持久化（写 novel_parse_log）。</p>
 *
 * <h2>为什么内存 AtomicLong 兜底</h2>
 * <p>用 {@code ConcurrentHashMap<jobId, AtomicLong>} 记录每个 job 的下一序号；
 * 服务重启后从 DB 的 MAX(sequence_no) 恢复。这样保证：
 * <ul>
 *   <li>同一 job 内序号严格递增</li>
 *   <li>断线重放时按序号补发</li>
 *   <li>服务重启不丢序号</li>
 * </ul>
 * </p>
 *
 * <h2>唯一索引兜底</h2>
 * <p>DDL {@code uk_novel_parse_log_job_seq} 保证 DB 层唯一性，即使并发也只写一次成功。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ParseEventSequenceManager {

    private final NovelParseLogMapper logMapper;

    /** jobId → next sequenceNo 原子计数器 */
    private final ConcurrentHashMap<Long, AtomicLong> counters = new ConcurrentHashMap<>();

    /**
     * 获取下一个 sequenceNo（懒加载 + 自动恢复）。
     */
    public long nextSequenceNo(long jobId) {
        return counters.computeIfAbsent(jobId, this::initCounter).incrementAndGet();
    }

    /**
     * 初始化计数器（从 DB MAX(sequence_no) 恢复）。
     */
    private AtomicLong initCounter(long jobId) {
        Long maxSeq = logMapper.selectMaxSequenceNo(jobId);
        long start = maxSeq == null ? 0L : maxSeq;
        log.debug("[ParseEventSeq] jobId={} 从 DB 恢复 sequenceNo 起点={}", jobId, start);
        return new AtomicLong(start);
    }

    /**
     * 清除计数器（任务完成 / 删除时调用，释放内存）。
     */
    public void clear(long jobId) {
        counters.remove(jobId);
    }
}