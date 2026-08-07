package com.zzdzz.business.novel.service.parser.internal;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.concurrent.ScheduledFuture;

/**
 * 审核倒计时状态 record（M2.5）。
 *
 * <p>每个解析任务在 REVIEW_WAITING 阶段持有一个 ReviewDeadline，
 * 内部维护 ScheduledFuture 用于取消 / 续期。</p>
 *
 * <h2>生命周期</h2>
 * <pre>
 *   创建 → 30s 倒计时启动
 *     ├── 用户提交指令 → cancel + 创建新 ReviewDeadline（剩余时间继续）
 *     ├── 用户点击"继续" → cancel（立即推 BOOK_OUTLINE）
 *     └── 30s 到期 → 自动推 BOOK_OUTLINE（ScheduledFuture 触发）
 * </pre>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Value
@Builder(toBuilder = true)
public class ReviewDeadline {

    /** 解析任务 id */
    Long jobId;

    /** 倒计时截止时间（OffsetDateTime，便于 SSE 推送给前端显示） */
    OffsetDateTime deadline;

    /** 倒计时剩余秒数（启动 / 续期时计算） */
    int initialSeconds;

    /** ScheduledFuture（用于 cancel） */
    ScheduledFuture<?> future;

    /** 是否已暂停（暂停时 future 不会被 cancel，deadline 已过则不再触发） */
    boolean paused;
}