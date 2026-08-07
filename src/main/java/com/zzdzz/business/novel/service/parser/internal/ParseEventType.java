package com.zzdzz.business.novel.service.parser.internal;

/**
 * 小说解析 - SSE 事件类型枚举。
 *
 * <p>对应 {@code novel_parse_log.event_type} 字段（DDL init-350 §④）。
 * 6 类事件 + 1 类控制事件，覆盖 4 阶段全流程推送 + 断线重放需求。</p>
 *
 * <h2>事件订阅</h2>
 * <p>前端通过 {@code GET /api/client/parser/{jobId}/stream} 订阅 SSE 事件流。
 * 断线重连时传 {@code lastSequenceNo}，服务端按序号补发遗漏事件。</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
public enum ParseEventType {

    /** 阶段开始（含 stage / total / message） */
    STAGE_START,

    /** 阶段进度（current / total / message） */
    STAGE_PROGRESS,

    /** 章节完成（chapterId / chapterIndex / status） */
    CHAPTER_DONE,

    /** 进入审核等待（含 30s 倒计时 deadline + 章节列表） */
    REVIEW_WAIT,

    /** 用户审核动作（approve/merge/split/rename/delete + payload） */
    REVIEW_ACTION,

    /** 错误（含 errorCode / errorMessage） */
    ERROR,

    /** 全部完成（含 stats：chapters/characters/bookOutlineId） */
    DONE;

    /**
     * 事件名（用于 SSE {@code event:} 字段）。
     */
    public String eventName() {
        return name().toLowerCase();
    }
}