package com.zzdzz.business.novel.service.parser.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 指数退避重试工具单元测试。
 */
@DisplayName("BackoffRetry 指数退避")
class BackoffRetryTest {

    @Test
    @DisplayName("computeBackoffMs：attempt=1 → ~1000ms（含 ±20% 抖动）")
    void computeBackoffAttempt1() {
        long ms = BackoffRetry.computeBackoffMs(1, 1000);
        assertTrue(ms >= 800 && ms <= 1200, "attempt=1 应在 [800, 1200] ms，实际: " + ms);
    }

    @Test
    @DisplayName("computeBackoffMs：attempt=2 → ~2000ms")
    void computeBackoffAttempt2() {
        long ms = BackoffRetry.computeBackoffMs(2, 1000);
        assertTrue(ms >= 1600 && ms <= 2400, "attempt=2 应在 [1600, 2400] ms，实际: " + ms);
    }

    @Test
    @DisplayName("computeBackoffMs：attempt=3 → ~4000ms")
    void computeBackoffAttempt3() {
        long ms = BackoffRetry.computeBackoffMs(3, 1000);
        assertTrue(ms >= 3200 && ms <= 4800, "attempt=3 应在 [3200, 4800] ms，实际: " + ms);
    }

    @Test
    @DisplayName("execute：首次成功 → 不重试")
    void executeFirstSuccess() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        String result = BackoffRetry.execute(
                () -> {
                    calls.incrementAndGet();
                    return "ok";
                },
                3, 1L,   // 极短退避（测试用）
                e -> true,
                null
        );
        assertEquals("ok", result);
        assertEquals(1, calls.get(), "首次成功不应重试");
    }

    @Test
    @DisplayName("execute：第 2 次成功 → 重试 1 次")
    void executeSecondSuccess() throws Exception {
        AtomicInteger calls = new AtomicInteger(0);
        String result = BackoffRetry.execute(
                () -> {
                    if (calls.incrementAndGet() < 2) {
                        throw new RuntimeException("timeout, attempt 1");
                    }
                    return "ok";
                },
                3, 1L,   // 最多 10ms 退避（测试快）
                e -> true,
                null
        );
        assertEquals("ok", result);
        assertEquals(2, calls.get(), "第 2 次成功应调用 2 次");
    }

    @Test
    @DisplayName("execute：3 次都失败 → 抛最后一次异常")
    void executeAllFailed() {
        AtomicInteger calls = new AtomicInteger(0);
        Exception ex = assertThrows(Exception.class, () -> BackoffRetry.execute(
                () -> {
                    calls.incrementAndGet();
                    throw new RuntimeException("timeout, always fail");
                },
                3, 1L,
                e -> true,
                null
        ));
        assertEquals(3, calls.get(), "应尝试 3 次后失败");
        assertTrue(ex.getMessage().contains("always fail"));
    }

    @Test
    @DisplayName("execute：不可重试异常 → 立即抛，不重试")
    void executeNonRetryable() {
        AtomicInteger calls = new AtomicInteger(0);
        Exception ex = assertThrows(Exception.class, () -> BackoffRetry.execute(
                () -> {
                    calls.incrementAndGet();
                    throw new IllegalArgumentException("参数错误，不可重试");
                },
                3, 1L,
                e -> false,   // 不可重试
                null
        ));
        assertEquals(1, calls.get(), "不可重试异常应只调用 1 次");
        assertTrue(ex instanceof IllegalArgumentException);
    }

    @Test
    @DisplayName("execute：onRetry 回调正确触发")
    void executeOnRetryCallback() throws Exception {
        AtomicInteger callbackCalls = new AtomicInteger(0);
        AtomicInteger lastNextAttempt = new AtomicInteger(0);
        AtomicLong lastBackoffMs = new AtomicLong(-1);

        BackoffRetry.execute(
                () -> {
                    if (callbackCalls.get() == 0) {
                        throw new RuntimeException("timeout");
                    }
                    return "ok";
                },
                3, 1L,
                e -> true,
                (nextAttempt, backoffMs, err) -> {
                    callbackCalls.incrementAndGet();
                    lastNextAttempt.set(nextAttempt);
                    lastBackoffMs.set(backoffMs);
                }
        );
        assertEquals(1, callbackCalls.get(), "应回调 1 次");
        assertEquals(2, lastNextAttempt.get(), "下次 attempt 应为 2");
        assertTrue(lastBackoffMs.get() >= 0);
    }
}