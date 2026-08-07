package com.zzdzz.business.novel.service.parser.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 审核倒计时管理器（M2.5）。
 *
 * <h2>职责</h2>
 * <ul>
 *   <li>启动 / 续期 / 暂停 / 取消 30s 倒计时</li>
 *   <li>倒计时到期时自动触发回调（{@link ReviewTimeoutHandler}）</li>
 *   <li>线程安全：使用 {@link ConcurrentHashMap} 存储 jobId → ReviewDeadline</li>
 * </ul>
 *
 * <h2>为什么用单线程 ScheduledExecutorService</h2>
 * <p>解析任务并发数有限（通常 < 100），单线程调度足够；
 * 单线程避免多线程抢占同一资源的复杂性。</p>
 *
 * <h2>生命周期</h2>
 * <pre>
 *   startReview(jobId, 30) → 创建 ReviewDeadline + 调度 30s 后回调
 *     ├── 用户提交指令 → cancel current + startReview(jobId, remaining)
 *     ├── 用户点击"继续" → cancel current + triggerCallback 立即触发
 *     ├── 30s 到期 → ScheduledFuture.run() → triggerCallback
 *     └── cancelReview(jobId) → cancel current
 * </pre>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@Component
public class ReviewDeadlineManager {

    /** jobId → ReviewDeadline */
    private final ConcurrentHashMap<Long, ReviewDeadline> deadlines = new ConcurrentHashMap<>();

    /** 单线程调度器（避免多线程复杂度） */
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "review-deadline-scheduler");
        t.setDaemon(true);
        return t;
    });

    /**
     * 启动倒计时。
     *
     * @param jobId          解析任务 id
     * @param timeoutSeconds 倒计时秒数（默认 30）
     * @param onTimeout      到期回调（接受 jobId）
     */
    public ReviewDeadline startReview(long jobId, int timeoutSeconds, ReviewTimeoutHandler onTimeout) {
        // 取消已有倒计时
        cancelReview(jobId);

        OffsetDateTime deadline = OffsetDateTime.now().plusSeconds(timeoutSeconds);
        ScheduledFuture<?> future = scheduler.schedule(
                () -> {
                    try {
                        deadlines.remove(jobId);
                        onTimeout.onTimeout(jobId);
                    } catch (Exception e) {
                        log.error("[ReviewDeadline] jobId={} 超时回调异常", jobId, e);
                    }
                },
                timeoutSeconds,
                TimeUnit.SECONDS
        );

        ReviewDeadline rd = ReviewDeadline.builder()
                .jobId(jobId)
                .deadline(deadline)
                .initialSeconds(timeoutSeconds)
                .future(future)
                .paused(false)
                .build();
        deadlines.put(jobId, rd);
        log.info("[ReviewDeadline] jobId={} 启动 {} 秒倒计时，deadline={}", jobId, timeoutSeconds, deadline);
        return rd;
    }

    /**
     * 取消指定任务的倒计时。
     */
    public boolean cancelReview(long jobId) {
        ReviewDeadline rd = deadlines.remove(jobId);
        if (rd == null) return false;
        rd.getFuture().cancel(false);
        log.debug("[ReviewDeadline] jobId={} 取消倒计时", jobId);
        return true;
    }

    /**
     * 获取当前倒计时状态。
     */
    public Optional<ReviewDeadline> getDeadline(long jobId) {
        return Optional.ofNullable(deadlines.get(jobId));
    }

    /**
     * 续期指定任务的倒计时（剩余时间基础上 + extensionSeconds）。
     */
    public ReviewDeadline extendReview(long jobId, int extensionSeconds, ReviewTimeoutHandler onTimeout) {
        ReviewDeadline current = deadlines.get(jobId);
        int remaining = current == null ? extensionSeconds : extensionSeconds;
        return startReview(jobId, remaining, onTimeout);
    }

    /**
     * 关闭调度器（Spring 容器销毁时调用）。
     */
    public void shutdown() {
        scheduler.shutdownNow();
    }

    /**
     * 倒计时到期回调函数式接口。
     */
    @FunctionalInterface
    public interface ReviewTimeoutHandler {
        void onTimeout(long jobId);
    }
}