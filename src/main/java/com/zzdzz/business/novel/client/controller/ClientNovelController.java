package com.zzdzz.business.novel.client.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.dto.GenerationStreamReq;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelChapterOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelCharacterMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelMaterialMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelOutlineMapper;
import com.zzdzz.business.novel.persistence.mapper.NovelProjectMapper;
import com.zzdzz.business.novel.service.generation.StreamedGenerationService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Collections;
import java.util.List;

/**
 * Client 端小说业务 controller（"我的"5 库）。
 *
 * <p>所有 list 端点自动按 {@code created_by = currentUserId} 过滤（"只看自己的"）。
 *
 * <p>权限码：my-* 系列（client 角色 1=USER / 2=VIP 全部已绑，详见 init-120-p4）。
 *
 * @author novel-generator
 * @since P4 D-14
 */
@Slf4j
@RestController
@RequestMapping("/api/client/novel")
@RequiredArgsConstructor
public class ClientNovelController {

    private final NovelProjectMapper projectMapper;
    private final NovelCharacterMapper characterMapper;
    private final NovelOutlineMapper outlineMapper;
    private final NovelChapterOutlineMapper chapterOutlineMapper;
    private final NovelChapterMapper chapterMapper;
    private final NovelMaterialMapper materialMapper;
    private final StreamedGenerationService streamedGenerationService;

    // ───── 我的项目库 ─────

    @GetMapping("/my-projects")
    @RequiresPermission("novel:my-project:list")
    public Result<PageResp<NovelProjectDO>> myProjects(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(listByCreator(current, size, projectMapper));
    }

    @PostMapping("/my-projects/generate-stream")
    @RequiresPermission("novel:my-project:generate")
    public SseEmitter myProjectGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    // ───── 我的角色档案 ─────

    @GetMapping("/my-characters")
    @RequiresPermission("novel:my-character:list")
    public Result<PageResp<NovelCharacterDO>> myCharacters(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(listByCreator(current, size, characterMapper));
    }

    @PostMapping("/my-characters/generate-stream")
    @RequiresPermission("novel:my-character:generate-stream")
    public SseEmitter myCharacterGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    // ───── 我的大纲 ─────

    @GetMapping("/my-outlines")
    @RequiresPermission("novel:my-outline:list")
    public Result<PageResp<NovelOutlineDO>> myOutlines(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(listByCreator(current, size, outlineMapper));
    }

    @PostMapping("/my-outlines/generate-stream")
    @RequiresPermission("novel:my-outline:generate")
    public SseEmitter myOutlineGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    // ───── 我的细纲 ─────

    @GetMapping("/my-chapter-outlines")
    @RequiresPermission("novel:my-chapter-outline:list")
    public Result<PageResp<NovelChapterOutlineDO>> myChapterOutlines(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(listByCreator(current, size, chapterOutlineMapper));
    }

    @PostMapping("/my-chapter-outlines/generate-stream")
    @RequiresPermission("novel:my-chapter-outline:generate")
    public SseEmitter myChapterOutlineGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    @PostMapping("/my-chapter-outlines/resume-stream")
    @RequiresPermission("novel:my-chapter-outline:resume")
    public SseEmitter myChapterOutlineResumeStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.resume(req);
    }

    // ───── 我的章节（成品库） ─────

    @GetMapping("/my-chapters")
    @RequiresPermission("novel:my-chapter:list")
    public Result<PageResp<NovelChapterDO>> myChapters(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(listByCreator(current, size, chapterMapper));
    }

    @PostMapping("/my-chapters/generate-stream")
    @RequiresPermission("novel:my-chapter:generate")
    public SseEmitter myChapterGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    @PostMapping("/my-chapters/resume-stream")
    @RequiresPermission("novel:my-chapter:resume")
    public SseEmitter myChapterResumeStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.resume(req);
    }

    // ───── 我的素材 ─────

    @GetMapping("/my-materials")
    @RequiresPermission("novel:my-material:list")
    public Result<PageResp<NovelMaterialDO>> myMaterials(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(listByCreator(current, size, materialMapper));
    }

    @PostMapping("/my-materials/generate-stream")
    @RequiresPermission("novel:my-material:generate")
    public SseEmitter myMaterialGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    // ───── 通用 helper：按 created_by 过滤分页 ─────

    private <T> PageResp<T> listByCreator(
            Long current, Long size,
            com.baomidou.mybatisplus.core.mapper.BaseMapper<T> mapper) {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "未登录或 token 无效");
        }
        Page<T> page = new Page<>(current, size);
        // P4 D-14: T 继承 BaseAuditEntity（6 字段），用字符串列名查 created_by / create_time / deleted
        // 用 QueryWrapper（非 Lambda）支持字符串列名
        com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<T> wrapper =
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<>();
        wrapper.eq("created_by", userId);
        wrapper.eq("deleted", 0);
        wrapper.orderByDesc("create_time");
        IPage<T> result = mapper.selectPage(page, wrapper);
        return PageResp.<T>builder()
                .records(result.getRecords() == null ? Collections.emptyList() : result.getRecords())
                .total(result.getTotal())
                .current(current)
                .size(size)
                .build();
    }
}