package com.zzdzz.business.novel.client.controller;

import com.zzdzz.business.novel.api.dto.NovelChapterOutlineQueryDTO;
import com.zzdzz.business.novel.api.form.NovelChapterOutlineCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelChapterOutlineUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelChapterOutlineDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterOutlineListVO;
import com.zzdzz.business.novel.service.NovelChapterOutlineService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.result.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.annotation.Validated;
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
 * Client 端"我的细纲"CRUD（P2 Day 1 新增，2026-08-13）。
 *
 * <p>补漏背景：一键 AI 生成向导之前没有 createMyChapterOutline，
 * fallback 用大纲 ID 占位，导致 ChapterGenContextLoader 查不到细纲 → RAG 上下文静默丢字段。
 * 补 client 端 CRUD 后，前端可以直接走完整链路：
 * <pre>
 *   createMyOutline → createMyChapterOutline → createMyChapter → streamGenerate
 * </pre>
 *
 * <p>权限码（init-145 脚本补齐）：
 * <ul>
 *   <li>{@code novel:my-chapter-outline:create}  - POST</li>
 *   <li>{@code novel:my-chapter-outline:list}    - GET（init-140 已存在）</li>
 *   <li>{@code novel:my-chapter-outline:update}  - PUT</li>
 *   <li>{@code novel:my-chapter-outline:delete}  - DELETE</li>
 * </ul>
 *
 * @author novel-generator
 * @since P2 Day 1 (2026-08-13)
 */
@Slf4j
@RestController
@RequestMapping("/api/client/novel/my-chapter-outlines")
@RequiredArgsConstructor
@Validated
public class ClientNovelChapterOutlineController {

    private final NovelChapterOutlineService service;

    @PostMapping
    @RequiresPermission("novel:my-chapter-outline:create")
    public Result<Long> create(@Valid @RequestBody NovelChapterOutlineCreateFormReq form) {
        return Result.success(service.create(form));
    }

    @GetMapping
    @RequiresPermission("novel:my-chapter-outline:list")
    public Result<PageResp<NovelChapterOutlineListVO>> list(
        @RequestParam(required = false) Long projectId,
        @RequestParam(required = false) Long outlineId,
        @RequestParam(required = false) Long volumeId,
        @RequestParam(required = false) Short status,
        @RequestParam(required = false) String keyword,
        @RequestParam(defaultValue = "1") Long current,
        @RequestParam(defaultValue = "20") Long size
    ) {
        NovelChapterOutlineQueryDTO query = NovelChapterOutlineQueryDTO.builder()
                .projectId(projectId)
                .outlineId(outlineId)
                .volumeId(volumeId)
                .status(status)
                .keyword(keyword)
                .current(current)
                .size(size)
                .build();
        return Result.success(service.list(query));
    }

    @GetMapping("/{id}")
    @RequiresPermission("novel:my-chapter-outline:list")
    public Result<NovelChapterOutlineDetailVO> get(
        @PathVariable @NotNull @Min(1) Long id
    ) {
        return Result.success(service.get(id));
    }

    @PutMapping("/{id}")
    @RequiresPermission("novel:my-chapter-outline:update")
    public Result<Void> update(
        @PathVariable @NotNull @Min(1) Long id,
        @Valid @RequestBody NovelChapterOutlineUpdateFormReq form
    ) {
        service.update(id, form);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    @RequiresPermission("novel:my-chapter-outline:delete")
    public Result<Void> delete(
        @PathVariable @NotNull @Min(1) Long id
    ) {
        service.delete(id);
        return Result.success();
    }
}