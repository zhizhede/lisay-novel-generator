package com.zzdzz.business.novel.client.controller;

import com.zzdzz.business.novel.api.dto.ParseJobDetailDTO;
import com.zzdzz.business.novel.api.form.ParseStartForm;
import com.zzdzz.business.novel.service.parser.ChapterOutlineService;
import com.zzdzz.business.novel.service.parser.ChapterReviewService;
import com.zzdzz.business.novel.service.parser.NovelParseJobService;
import com.zzdzz.business.novel.service.parser.internal.ChapterInstruction;
import com.zzdzz.business.novel.service.parser.internal.ParseSseRegistry;
import com.zzdzz.business.novel.service.parser.internal.ParseSseReplayService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;

/**
 * Client 端小说解析 Controller（M2.7）。
 *
 * <h2>6 个 REST 端点</h2>
 * <pre>
 *   POST  /api/client/parser/parse          上传 TXT + 启动解析
 *   GET   /api/client/parser/{jobId}        查询详情
 *   GET   /api/client/parser/{jobId}/stream SSE 订阅（含 lastSequenceNo 断线重放）
 *   POST  /api/client/parser/{jobId}/review 提交审核指令（MERGE/SPLIT/RENAME/DELETE/APPROVE）
 *   POST  /api/client/parser/{jobId}/confirm 用户确认（推下一阶段）
 *   GET   /api/client/parser                任务列表（按项目筛选）
 *   DELETE /api/client/parser/{jobId}       软删除任务（仅 COMPLETED/FAILED）
 * </pre>
 *
 * <h2>权限码</h2>
 * <p>{@code novel:parser:*} 系列（init-355 注入）</p>
 *
 * @author novel-generator
 * @since 2026-08-08
 */
@Slf4j
@RestController
@RequestMapping("/api/client/parser")
@RequiredArgsConstructor
public class ClientNovelParseController {

    /** SSE 默认超时 5 分钟（前端断线后服务端清理） */
    public static final long SSE_TIMEOUT_MS = 5L * 60L * 1000L;

    private final NovelParseJobService jobService;
    private final ChapterReviewService reviewService;
    private final ChapterOutlineService outlineService;
    private final ParseSseRegistry sseRegistry;
    private final ParseSseReplayService replayService;

    // ───── 启动解析（multipart 上传） ─────

    @PostMapping("/parse")
    @RequiresPermission("novel:parser:start")
    public Result<Long> parse(
            @RequestParam("file") MultipartFile file,
            @RequestParam("projectId") Long projectId,
            @RequestParam(value = "createProject", required = false) Boolean createProject,
            @RequestParam(value = "projectName", required = false) String projectName,
            @RequestParam(value = "llmModelId", required = false) Long llmModelId,
            @RequestParam(value = "maxChapters", required = false) Integer maxChapters,
            @RequestParam(value = "reviewTimeoutSeconds", required = false) Integer reviewTimeoutSeconds,
            @RequestParam(value = "enableRag", required = false) Boolean enableRag
    ) {
        // 构造 ParseStartForm（Spring @ModelAttribute 风格）
        ParseStartForm form = new ParseStartForm();
        form.setFile(file);
        form.setProjectId(projectId);
        form.setCreateProject(createProject != null && createProject);
        form.setProjectName(projectName);
        form.setLlmModelId(llmModelId);
        form.setMaxChapters(maxChapters);
        form.setReviewTimeoutSeconds(reviewTimeoutSeconds == null ? 30 : reviewTimeoutSeconds);
        form.setEnableRag(enableRag == null ? Boolean.TRUE : enableRag);
        long jobId = jobService.startJob(form);
        return Result.success(jobId);
    }

    // ───── 查询详情 ─────

    @GetMapping("/{jobId}")
    @RequiresPermission("novel:parser:get")
    public Result<ParseJobDetailDTO> get(@PathVariable Long jobId) {
        return Result.success(jobService.getJobDetail(jobId));
    }

    // ───── SSE 订阅 + 断线重放 ─────

    @GetMapping(value = "/{jobId}/stream", produces = org.springframework.http.MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequiresPermission("novel:parser:stream")
    public SseEmitter stream(
            @PathVariable Long jobId,
            @RequestParam(value = "lastSequenceNo", defaultValue = "0") Long lastSequenceNo
    ) {
        // 校验权限（getJobDetail 内部已校验）
        jobService.getJobDetail(jobId);

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        sseRegistry.register(jobId, emitter);

        // 断线重放（lastSequenceNo > 0 时）
        if (lastSequenceNo > 0) {
            try {
                int replayed = replayService.replayTo(emitter, jobId, lastSequenceNo);
                log.info("[Parse/SSE] jobId={} 重放 {} 个事件，lastSequenceNo={}",
                        jobId, replayed, lastSequenceNo);
            } catch (Exception e) {
                log.warn("[Parse/SSE] jobId={} 重放失败", jobId, e);
            }
        }

        // 注册完成 / 超时回调
        emitter.onCompletion(() -> sseRegistry.unregister(jobId, emitter));
        emitter.onTimeout(() -> sseRegistry.unregister(jobId, emitter));
        emitter.onError(e -> sseRegistry.unregister(jobId, emitter));
        return emitter;
    }

    // ───── 提交审核指令 ─────

    @PostMapping("/{jobId}/review")
    @RequiresPermission("novel:parser:review")
    public Result<String> review(
            @PathVariable Long jobId,
            @RequestBody ChapterInstruction instruction
    ) {
        if (instruction == null || instruction.getType() == null) {
            throw new BizException(ResultCode.BAD_REQUEST, "指令类型不能为空");
        }
        String result = reviewService.submitInstruction(jobId, instruction);
        return Result.success(result);
    }

    // ───── 用户确认（推下一阶段） ─────

    @PostMapping("/{jobId}/confirm")
    @RequiresPermission("novel:parser:confirm")
    public Result<Void> confirm(@PathVariable Long jobId) {
        reviewService.confirm(jobId);
        return Result.success();
    }

    // ───── 任务列表 ─────

    @GetMapping
    @RequiresPermission("novel:parser:list")
    public Result<List<ParseJobDetailDTO>> list(
            @RequestParam(value = "projectId", required = false) Long projectId,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size
    ) {
        return Result.success(jobService.listJobs(projectId, page, size));
    }

    // ───── 软删除（仅 COMPLETED / FAILED 可删，运行中任务必须先 cancel 或等待完成） ─────

    @DeleteMapping("/{jobId}")
    @RequiresPermission("novel:parser:delete")
    public Result<Void> delete(@PathVariable Long jobId) {
        jobService.deleteJob(jobId);
        return Result.success();
    }

    // ───── 以章节为单位重试章纲生成（异步） ─────
    //
    //   POST /api/client/parser/{jobId}/chapters/{chapterId}/retry-outline
    //   权限码: novel:parser:retry-outline
    //   适用状态: 仅 outline_status=3（失败）可触发；=2（已成功）一律返回 200 + REJECTED
    //   适用阶段: 任务 stage ∈ {CHAPTER_OUTLINE, COMPLETED}（已完成任务也允许事后补救）
    //   响应: 立即返回 200，LLM 调用在线程池异步执行，通过 SSE chapter_retry 事件回推

    @PostMapping("/{jobId}/chapters/{chapterId}/retry-outline")
    @RequiresPermission("novel:parser:retry-outline")
    public Result<Void> retryOutline(
            @PathVariable Long jobId,
            @PathVariable Long chapterId
    ) {
        // 前置权限校验：确认当前用户能访问该 job（getJobDetail 内部做了项目隔离）
        jobService.getJobDetail(jobId);
        // 跨 bean 调用 → @Async 生效（不同线程池）
        outlineService.retryChapterOutline(jobId, chapterId);
        return Result.success();
    }
}