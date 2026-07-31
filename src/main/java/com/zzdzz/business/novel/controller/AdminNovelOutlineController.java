package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.dto.NovelOutlineQueryDTO;
import com.zzdzz.business.novel.api.form.NovelOutlineCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelOutlineUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelOutlineDetailVO;
import com.zzdzz.business.novel.api.vo.NovelOutlineListVO;
import com.zzdzz.business.novel.service.NovelOutlineService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin 端大纲 Controller（业务侧 §3 ④，5 个 CRUD 端点）。
 *
 * <p>所有端点需 {@code novel:outline:*} 权限。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/novel/outlines")
@RequiredArgsConstructor
public class AdminNovelOutlineController {

    private final NovelOutlineService outlineService;

    @GetMapping
    @RequiresPermission("novel:outline:list")
    public Result<PageResp<NovelOutlineListVO>> list(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) String structureType,
            @RequestParam(required = false) Short status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        NovelOutlineQueryDTO query = NovelOutlineQueryDTO.builder()
                .projectId(projectId)
                .structureType(structureType)
                .status(status)
                .keyword(keyword)
                .current(current)
                .size(size)
                .build();
        return Result.success(outlineService.list(query));
    }

    @GetMapping("/{id}")
    @RequiresPermission("novel:outline:list")
    public Result<NovelOutlineDetailVO> get(@PathVariable Long id) {
        return Result.success(outlineService.get(id));
    }

    @PostMapping
    @RequiresPermission("novel:outline:create")
    public Result<Long> create(@Valid @RequestBody NovelOutlineCreateFormReq form) {
        return Result.success(outlineService.create(form));
    }

    @PutMapping("/{id}")
    @RequiresPermission("novel:outline:update")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody NovelOutlineUpdateFormReq form) {
        outlineService.update(id, form);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @RequiresPermission("novel:outline:delete")
    public Result<Void> delete(@PathVariable Long id) {
        outlineService.delete(id);
        return Result.success();
    }
}