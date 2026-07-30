package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.vo.NovelChapterVersionDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterVersionListVO;
import com.zzdzz.business.novel.service.NovelChapterVersionService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.web.BaseController;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Admin 端章节版本 Controller（V1：只读 2 端点）。
 *
 * <p>对应 {@code novel_chapter_version} 表的版本历史与详情查看。
 *
 * <p>权限码：{@code novel:chapter:list}（版本查询与章节列表共用同一权限码粒度）。
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class AdminNovelChapterVersionController extends BaseController {

    private final NovelChapterVersionService versionService;

    /** 章节下所有版本（按 createTime 升序）。 */
    @GetMapping("/api/admin/novel/chapters/{chapterId}/versions")
    @RequiresPermission("novel:chapter:list")
    public Result<List<NovelChapterVersionListVO>> listByChapter(@PathVariable Long chapterId) {
        return ok(versionService.listByChapter(chapterId));
    }

    /** 单版本详情（含 content + generationParams + userFeedback）。 */
    @GetMapping("/api/admin/novel/versions/{id}")
    @RequiresPermission("novel:chapter:list")
    public Result<NovelChapterVersionDetailVO> getDetail(@PathVariable Long id) {
        return ok(versionService.getDetail(id));
    }
}