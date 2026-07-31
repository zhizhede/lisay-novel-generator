package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.dto.ChapterOutlineGenReq;
import com.zzdzz.business.novel.api.dto.ChapterOutlineGenResp;
import com.zzdzz.business.novel.service.generation.NovelChapterOutlineGenerationService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.result.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin 端章节细纲生成 Controller（P3 Day 3）。
 *
 * <p>单端点同步触发细纲 AI 生成。AI 返回 JSON（含 title / summary / conflict /
 * emotionArc / keyScenes / wordCountTarget），解析后回写到 chapter_outline 字段。
 *
 * <p>权限：{@code novel:chapter-outline:generate}
 *
 * @author novel-generator
 * @since P3 Day 3 (2026-08-01)
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/novel/chapter-outlines")
@RequiredArgsConstructor
public class AdminNovelChapterOutlineGenerationController {

    private final NovelChapterOutlineGenerationService chapterOutlineGenerationService;

    /**
     * 生成章节细纲（同步阻塞）。
     *
     * <p>细纲是过程产物，每次生成覆盖式更新字段（不另存快照）。
     * 章节细纲状态：0/5 → 1 → 2 | 5
     */
    @PostMapping("/generate")
    @RequiresPermission("novel:chapter-outline:generate")
    public Result<ChapterOutlineGenResp> generate(@RequestBody ChapterOutlineGenReq req) {
        log.info("[细纲生成请求] chapterOutlineId={} userInput.len={}",
            req.getChapterOutlineId(), req.getUserInput() == null ? 0 : req.getUserInput().length());
        return Result.success(chapterOutlineGenerationService.generateChapterOutline(req));
    }
}