package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.dto.GenerationStreamReq;
import com.zzdzz.business.novel.service.generation.StreamedGenerationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 流式生成统一 Controller（P4 D-14 / D-16 断点续传）。
 *
 * <p>4 种生成类型共用一个 controller，按 {@code req.kind} 路由：
 * <ul>
 *   <li>{@code chapter}           → {@code /api/admin/novel/chapter/generate-stream}</li>
 *   <li>{@code chapter-outline}   → {@code /api/admin/novel/chapter-outline/generate-stream}</li>
 *   <li>{@code outline}           → {@code /api/admin/novel/outline/generate-stream}</li>
 *   <li>{@code material}          → {@code /api/admin/novel/material/generate-stream}</li>
 * </ul>
 *
 * <p><b>P4 D-16 断点续传</b>：每个 kind 对应一个 {@code /resume-stream} 端点。
 * 客户端调 generate 中断后，把已 accumulated 内容 + resumeToken 写到 /resume-stream，
 * 服务端用 prompt continuation 从 accumulated 末尾继续生成。
 *
 * <p>所有端点返回 {@code text/event-stream}（SSE），事件类型：
 * <ul>
 *   <li>{@code delta}  —— 每个 token 增量（payload: { text, accumulated }，resume 时 accumulated 含 prior）</li>
 *   <li>{@code done}   —— 流式完成（payload: { entityId, meta }，meta.resumed=true 表示续写）</li>
 *   <li>{@code error}  —— 流式错误（payload: { message }）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P4 D-14（2026-08-05）/ D-16（2026-08-06）
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/novel")
@RequiredArgsConstructor
public class AdminNovelGenerationStreamController {

    private final StreamedGenerationService streamedGenerationService;

    /** 章节正文流式生成。 */
    @PostMapping(value = "/chapter/generate-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chapterStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req.toBuilder().kind("chapter").build());
    }

    /** 章节细纲流式生成。 */
    @PostMapping(value = "/chapter-outline/generate-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chapterOutlineStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req.toBuilder().kind("chapter-outline").build());
    }

    /** 项目大纲流式生成。 */
    @PostMapping(value = "/outline/generate-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter outlineStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req.toBuilder().kind("outline").build());
    }

    /** 素材流式生成。 */
    @PostMapping(value = "/material/generate-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter materialStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req.toBuilder().kind("material").build());
    }

    // ─────────────────────────────────────────────────────────────
    // P4 D-16: 4 个断点续传端点
    // ─────────────────────────────────────────────────────────────

    /** 章节正文断点续传。 */
    @PostMapping(value = "/chapter/resume-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chapterResumeStream(@RequestBody GenerationStreamReq req) {
        verifyResumeToken(req);
        return streamedGenerationService.resume(req.toBuilder().kind("chapter").build());
    }

    /** 章节细纲断点续传。 */
    @PostMapping(value = "/chapter-outline/resume-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chapterOutlineResumeStream(@RequestBody GenerationStreamReq req) {
        verifyResumeToken(req);
        return streamedGenerationService.resume(req.toBuilder().kind("chapter-outline").build());
    }

    /** 项目大纲断点续传。 */
    @PostMapping(value = "/outline/resume-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter outlineResumeStream(@RequestBody GenerationStreamReq req) {
        verifyResumeToken(req);
        return streamedGenerationService.resume(req.toBuilder().kind("outline").build());
    }

    /** 素材断点续传。 */
    @PostMapping(value = "/material/resume-stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter materialResumeStream(@RequestBody GenerationStreamReq req) {
        verifyResumeToken(req);
        return streamedGenerationService.resume(req.toBuilder().kind("material").build());
    }

    /**
     * 校验 resume token：失败抛 BizException → controller advice 转 400。
     */
    private void verifyResumeToken(GenerationStreamReq req) {
        if (!streamedGenerationService.verifyResumeToken(req)) {
            throw new com.zzdzz.common.exception.BizException(
                    com.zzdzz.common.result.ResultCode.AI_INPUT_INVALID_CHARSET,
                    "resumeToken 校验失败");
        }
    }
}