package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.dto.ChapterGenReq;
import com.zzdzz.business.novel.api.dto.ChapterGenResp;
import com.zzdzz.business.novel.service.generation.NovelChapterGenerationService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.result.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin 端章节正文生成 Controller（P3 Day 3）。
 *
 * <p>单端点同步触发 AI 生成（V1）。V2 接入工作流走异步。
 *
 * <p>权限：{@code novel:chapter:generate}（由 {@code scripts/init-110-novel-permissions.sql} 增量 SQL 补齐）
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/novel/chapters")
@RequiredArgsConstructor
public class AdminNovelChapterGenerationController {

    private final NovelChapterGenerationService chapterGenerationService;

    /**
     * 生成章节正文（同步阻塞）。
     *
     * <p>每次生成会创建新的 chapter_version 快照，不覆盖历史。
     * 章节状态：0/5 → 1 (GENERATING) → 2 (GENERATED) | 5 (FAILED)
     */
    @PostMapping("/generate")
    @RequiresPermission("novel:chapter:generate")
    public Result<ChapterGenResp> generate(@RequestBody ChapterGenReq req) {
        log.info("[章节生成请求] chapterId={} userInput.len={}",
            req.getChapterId(), req.getUserInput() == null ? 0 : req.getUserInput().length());
        return Result.success(chapterGenerationService.generateChapter(req));
    }
}