package com.zzdzz.business.novel.service.parser.internal;

import com.zzdzz.business.novel.persistence.mapper.NovelParseLogMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * 解析事件 sequenceNo 管理器单元测试。
 */
@DisplayName("ParseEventSequenceManager 序号管理")
class ParseEventSequenceManagerTest {

    private NovelParseLogMapper logMapper;
    private ParseEventSequenceManager manager;

    @BeforeEach
    void setUp() {
        logMapper = mock(NovelParseLogMapper.class);
        manager = new ParseEventSequenceManager(logMapper);
    }

    @Test
    @DisplayName("nextSequenceNo：首次调用 → 1（从 0 起递增）")
    void firstSequence() {
        when(logMapper.selectMaxSequenceNo(100L)).thenReturn(0L);

        long seq = manager.nextSequenceNo(100L);

        assertEquals(1L, seq);
    }

    @Test
    @DisplayName("nextSequenceNo：DB 中有 MAX → 从 MAX+1 起递增")
    void recoverFromDb() {
        when(logMapper.selectMaxSequenceNo(100L)).thenReturn(50L);

        assertEquals(51L, manager.nextSequenceNo(100L));
        assertEquals(52L, manager.nextSequenceNo(100L));
        assertEquals(53L, manager.nextSequenceNo(100L));
    }

    @Test
    @DisplayName("nextSequenceNo：不同 jobId 独立计数")
    void differentJobsIndependent() {
        when(logMapper.selectMaxSequenceNo(100L)).thenReturn(0L);
        when(logMapper.selectMaxSequenceNo(200L)).thenReturn(10L);

        assertEquals(1L, manager.nextSequenceNo(100L));
        assertEquals(11L, manager.nextSequenceNo(200L));
        assertEquals(2L, manager.nextSequenceNo(100L));
    }

    @Test
    @DisplayName("nextSequenceNo：10 线程并发 → 单调递增且无重复")
    void concurrentIncrement() throws Exception {
        when(logMapper.selectMaxSequenceNo(100L)).thenReturn(0L);
        int threadCount = 10;
        int callsPerThread = 100;
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);

        AtomicInteger counter = new AtomicInteger(0);
        Set<Long> sequenceSet = java.util.Collections.synchronizedSet(new HashSet<>());

        java.util.concurrent.CountDownLatch latch = new java.util.concurrent.CountDownLatch(threadCount);
        for (int t = 0; t < threadCount; t++) {
            pool.submit(() -> {
                try {
                    for (int i = 0; i < callsPerThread; i++) {
                        long seq = manager.nextSequenceNo(100L);
                        sequenceSet.add(seq);
                        counter.incrementAndGet();
                    }
                } finally {
                    latch.countDown();
                }
            });
        }
        assertTrue(latch.await(10, TimeUnit.SECONDS));
        pool.shutdown();

        assertEquals(threadCount * callsPerThread, counter.get(), "总调用次数应正确");
        assertEquals(threadCount * callsPerThread, sequenceSet.size(),
                "sequenceNo 应无重复，实际: " + sequenceSet.size());
    }

    @Test
    @DisplayName("clear：清除 jobId 计数器 → 下次 nextSequenceNo 重新从 DB 加载")
    void clearCounter() {
        when(logMapper.selectMaxSequenceNo(100L)).thenReturn(0L);

        manager.nextSequenceNo(100L);  // 1
        manager.nextSequenceNo(100L);  // 2
        manager.clear(100L);

        // 模拟 DB 重启后有更多事件
        when(logMapper.selectMaxSequenceNo(100L)).thenReturn(100L);
        assertEquals(101L, manager.nextSequenceNo(100L));
    }
}