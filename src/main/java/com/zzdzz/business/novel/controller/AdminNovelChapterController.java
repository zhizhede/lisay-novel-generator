package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.vo.NovelChapterDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterListVO;
import com.zzdzz.business.novel.service.NovelChapterService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.web.BaseController;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Admin 端章节 Controller（V1：只读 2 端点）。
 *
 * <p>对应业务侧 §3 ④ 树形大纲的子模块 — 章节列表 + 详情。
 * <ul>
 *   <li>{@code GET /api/admin/novel/projects/{projectId}/chapters} —— 列出项目下章节</li>
 *   <li>{@code GET /api/admin/novel/chapters/{id}} —— 单章节详情（含 current version content）</li>
 * </ul>
 *
 * <p>章节生成 / 发布 / 编辑待 Day 2+ 推进。
 *
 * <p>权限码：{@code novel:chapter:list}（init-110-novel-permissions.sql 已预置）。
 *
 * @author novel-generator
 * @since P3 Day 1 (2026-07-31)
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class AdminNovelChapterController extends BaseController {

    private final NovelChapterService chapterService;

    /** 列出项目下章节（按 chapterNo 升序）。 */
    @GetMapping("/api/admin/novel/projects/{projectId}/chapters")
    @RequiresPermission("novel:chapter:list")
    public Result<List<NovelChapterListVO>> listByProject(
            @PathVariable Long projectId,
            @RequestParam(required = false) Long volumeId,
            @RequestParam(required = false) Integer status) {
        return ok(chapterService.listByProject(projectId, volumeId, status));
    }

    /** 单章节详情（含 current version content）。 */
    @GetMapping("/api/admin/novel/chapters/{id}")
    @RequiresPermission("novel:chapter:list")
    public Result<NovelChapterDetailVO> getDetail(@PathVariable Long id) {
        return ok(chapterService.getDetail(id));
    }
}