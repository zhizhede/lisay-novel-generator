package com.zzdzz.business.novel.service.parser.internal;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * 小说解析 - 事件发布器接口。
 *
 * <h2>职责</h2>
 * <p>统一封装"事件持久化 + SSE 推送"两个动作，保证两边数据一致：
 * <ul>
 *   <li>写入 {@code novel_parse_log} 表（事件溯源 + 断线重放）</li>
 *   <li>通过 {@code SseStreamSupport} 推送 SSE 事件给前端</li>
 * </ul>
 *
 * <h2>sequenceNo 单调递增</h2>
 * <p>每个 job 内的 sequenceNo 单调递增，前端断线重连时传 lastSequenceNo，
 * 服务端按序号补发遗漏事件。sequenceNo 通过 DB 的 {@code uk_novel_parse_log_job_seq}
 * 唯一索引保证不重复（高并发下用乐观锁 / 序列号服务兜底）。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public interface ParseEventPublisher {

    /**
     * 发布一个阶段开始事件。
     */
    void publishStageStart(long jobId, ParseStage stage, int total, String message);

    /**
     * 发布一个阶段进度事件。
     */
    void publishStageProgress(long jobId, ParseStage stage, int current, int total, String message);

    /**
     * 发布一个章节完成事件。
     */
    void publishChapterDone(long jobId, ParseStage stage, long chapterId, int chapterIndex, String status);

    /**
     * 发布审核等待事件（含 30s 倒计时）。
     */
    void publishReviewWait(long jobId, java.time.OffsetDateTime deadline, JsonNode chaptersPayload);

    /**
     * 发布用户审核动作事件。
     */
    void publishReviewAction(long jobId, String action, JsonNode payload);

    /**
     * 发布错误事件。
     */
    void publishError(long jobId, ParseStage stage, String errorCode, String errorMessage);

    /**
     * 发布全部完成事件。
     */
    void publishDone(long jobId, JsonNode statsPayload);
}