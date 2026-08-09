package com.zzdzz.business.novel.service.parser.internal;

import lombok.extern.slf4j.Slf4j;

import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * 指数退避重试工具（M2.3 设计文档 §6.3）。
 *
 * <h2>退避策略</h2>
 * <ul>
 *   <li>第 1 次重试：1s 后</li>
 *   <li>第 2 次重试：2s 后</li>
 *   <li>第 3 次重试：4s 后</li>
 *   <li>每次叠加 ±20% 抖动，避免雪崩</li>
 * </ul>
 *
 * <h2>使用场景</h2>
 * <p>LLM 调用（限流 / 网络瞬时错误）、JSON 解析失败等可重试错误。
 * 业务错误（参数错 / 权限拒绝）不重试。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
public final class BackoffRetry {

    /** 默认初始退避 1s，最大 3 次 */
    public static final int DEFAULT_MAX_ATTEMPTS = 3;
    public static final long DEFAULT_INITIAL_BACKOFF_MS = 1000L;
    public static final double DEFAULT_BACKOFF_MULTIPLIER = 2.0;
    public static final double DEFAULT_JITTER_RATIO = 0.2;

    private BackoffRetry() {
    }

    /**
     * 执行带退避重试的操作。
     *
     * @param <T>            返回类型
     * @param operation      要执行的操作
     * @param maxAttempts    最大尝试次数（含首次）
     * @param initialBackoffMs 初始退避毫秒
     * @param retryable      是否可重试的异常谓词
     * @param onRetry        每次重试前的回调（attempt = 第几次尝试，从 2 开始）
     * @return 操作结果
     * @throws Exception 最终失败时抛最后一次异常
     */
    public static <T> T execute(
            Operation<T> operation,
            int maxAttempts,
            long initialBackoffMs,
            Predicate<Throwable> retryable,
            RetryCallback onRetry
    ) throws Exception {
        // 防御性兜底（2026-08-09 教训）：调用方传 null 会导致 retryable.test(e) NPE，
        // 让任务每次首调即异常、永远不重试。null → 重试所有异常。
        if (retryable == null) {
            retryable = e -> true;
            log.debug("[Backoff] retryable 为 null，使用默认策略（重试所有异常）");
        }

        Throwable lastError = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                return operation.run();
            } catch (Exception e) {
                lastError = e;
                if (attempt >= maxAttempts || !retryable.test(e)) {
                    throw e;
                }
                long backoffMs = computeBackoffMs(attempt, initialBackoffMs);
                log.warn("[Backoff] attempt {}/{} 失败，{}ms 后重试：{}",
                        attempt, maxAttempts, backoffMs, e.getMessage());
                if (onRetry != null) {
                    onRetry.onRetry(attempt + 1, backoffMs, e);
                }
                Thread.sleep(backoffMs);
            }
        }
        // 理论上不可达（要么成功要么抛异常）
        if (lastError instanceof Exception) {
            throw (Exception) lastError;
        }
        throw new RuntimeException("Backoff retry failed", lastError);
    }

    /**
     * 计算退避时间（带 ±20% 抖动）。
     */
    static long computeBackoffMs(int attempt, long initialBackoffMs) {
        // attempt=1 → 第 1 次重试的等待 = initial * 2^0 = initial
        // attempt=2 → 第 2 次重试的等待 = initial * 2^1 = 2*initial
        double base = initialBackoffMs * Math.pow(DEFAULT_BACKOFF_MULTIPLIER, attempt - 1);
        double jitter = base * DEFAULT_JITTER_RATIO;
        double actual = base + ThreadLocalRandom.current().nextDouble(-jitter, jitter);
        return Math.max(0, (long) actual);
    }

    /**
     * 操作函数式接口。
     */
    @FunctionalInterface
    public interface Operation<T> {
        T run() throws Exception;
    }

    /**
     * 重试回调。
     */
    @FunctionalInterface
    public interface RetryCallback {
        void onRetry(int nextAttempt, long backoffMs, Throwable lastError);
    }
}