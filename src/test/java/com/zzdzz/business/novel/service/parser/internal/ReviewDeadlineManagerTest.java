package com.zzdzz.business.novel.service.parser.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 审核倒计时管理器单元测试。
 */
@DisplayName("ReviewDeadlineManager 倒计时")
class ReviewDeadlineManagerTest {

    private ReviewDeadlineManager manager;

    @BeforeEach
    void setUp() {
        manager = new ReviewDeadlineManager();
    }

    @AfterEach
    void tearDown() {
        manager.shutdown();
    }

    @Test
    @DisplayName("startReview + 倒计时到期 → 回调触发")
    void startAndTimeout() throws Exception {
        AtomicBoolean triggered = new AtomicBoolean(false);
        manager.startReview(100L, 1, jobId -> triggered.set(true));

        // 等 2 秒确保回调触发
        TimeUnit.SECONDS.sleep(2);
        assertTrue(triggered.get(), "1 秒倒计时到期应触发回调");
    }

    @Test
    @DisplayName("cancelReview → 回调不触发")
    void cancelBeforeTimeout() throws Exception {
        AtomicBoolean triggered = new AtomicBoolean(false);
        manager.startReview(100L, 5, jobId -> triggered.set(true));

        boolean cancelled = manager.cancelReview(100L);
        assertTrue(cancelled, "应能取消倒计时");

        TimeUnit.SECONDS.sleep(2);
        assertFalse(triggered.get(), "取消后回调不应触发");
    }

    @Test
    @DisplayName("cancelReview 多次：第二次返回 false")
    void cancelTwice() {
        manager.startReview(100L, 10, jobId -> {});
        assertTrue(manager.cancelReview(100L));
        assertFalse(manager.cancelReview(100L), "第二次取消应返回 false");
    }

    @Test
    @DisplayName("startReview 重复启动 → 旧的被取消")
    void restartCancelsOld() throws Exception {
        AtomicBoolean oldTriggered = new AtomicBoolean(false);
        AtomicBoolean newTriggered = new AtomicBoolean(false);

        manager.startReview(100L, 5, jobId -> oldTriggered.set(true));
        // 立即重新启动
        manager.startReview(100L, 1, jobId -> newTriggered.set(true));

        TimeUnit.SECONDS.sleep(2);
        assertFalse(oldTriggered.get(), "旧的倒计时应被取消");
        assertTrue(newTriggered.get(), "新的倒计时应触发");
    }

    @Test
    @DisplayName("getDeadline：未启动 → Optional.empty")
    void getDeadlineEmpty() {
        assertTrue(manager.getDeadline(999L).isEmpty());
    }

    @Test
    @DisplayName("getDeadline：已启动 → 返回 ReviewDeadline 含 deadline + initialSeconds")
    void getDeadlinePresent() {
        manager.startReview(100L, 30, jobId -> {});
        ReviewDeadline rd = manager.getDeadline(100L).orElse(null);
        assertNotNull(rd);
        assertEquals(100L, rd.getJobId());
        assertEquals(30, rd.getInitialSeconds());
        assertNotNull(rd.getDeadline());
        assertFalse(rd.isPaused());
    }
}