package com.zzdzz.business.novel.client.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.business.novel.api.dto.GenerationStreamReq;
import com.zzdzz.business.novel.api.form.NovelChapterCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelChapterUpdateFormReq;
import com.zzdzz.business.novel.api.form.NovelCharacterCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelCharacterUpdateFormReq;
import com.zzdzz.business.novel.api.form.MaterialCreateFormReq;
import com.zzdzz.business.novel.api.form.MaterialUpdateFormReq;
import com.zzdzz.business.novel.api.form.NovelOutlineCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelOutlineUpdateFormReq;
import com.zzdzz.business.novel.api.form.NovelProjectCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelProjectUpdateFormReq;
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
import com.zzdzz.business.novel.service.NovelChapterService;
import com.zzdzz.business.novel.service.NovelCharacterService;
import com.zzdzz.business.novel.service.NovelMaterialService;
import com.zzdzz.business.novel.service.NovelOutlineService;
import com.zzdzz.business.novel.service.NovelProjectService;
import com.zzdzz.business.novel.service.generation.StreamedGenerationService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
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
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import jakarta.validation.Valid;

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
    private final NovelProjectService novelProjectService;
    private final NovelCharacterService novelCharacterService;
    private final NovelOutlineService novelOutlineService;
    private final NovelChapterService novelChapterService;
    private final NovelMaterialService novelMaterialService;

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
    // list / get / create / update / delete 已迁出至 ClientNovelChapterOutlineController（P2 Day 1）
    // 原因：之前没有 CRUD 端点，一键 AI 生成向导用 oid 占位导致 RAG 静默丢字段。
    // 这里只保留流式生成 / 续传端点。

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

    // ════════════════════════════════════════════════════════════════════════════
    //  5 库 CRUD 端点（增 / 查 / 改 / 删，软删除 + created_by 强校验）
    // ════════════════════════════════════════════════════════════════════════════

    // ───── 我的项目库 ─────

    @PostMapping("/my-projects")
    @RequiresPermission("novel:my-project:create")
    public Result<Long> createMyProject(@Valid @RequestBody NovelProjectCreateFormReq req) {
        requireUserId();  // 触发 AuditMetaObjectHandler 自动填 created_by
        return Result.success(novelProjectService.create(req));
    }

    @GetMapping("/my-projects/{id}")
    @RequiresPermission("novel:my-project:list")
    public Result<NovelProjectDO> getMyProject(@PathVariable Long id) {
        requireUserId();
        NovelProjectDO o = projectMapper.selectById(id);
        ensureOwned(o, "项目", ResultCode.NOVEL_PROJECT_NOT_FOUND, ResultCode.NOVEL_PROJECT_ACCESS_DENIED);
        return Result.success(o);
    }

    @PutMapping("/my-projects/{id}")
    @RequiresPermission("novel:my-project:update")
    public Result<Void> updateMyProject(@PathVariable Long id,
                                       @Valid @RequestBody NovelProjectUpdateFormReq req) {
        requireUserId();
        NovelProjectDO o = projectMapper.selectById(id);
        ensureOwned(o, "项目", ResultCode.NOVEL_PROJECT_NOT_FOUND, ResultCode.NOVEL_PROJECT_ACCESS_DENIED);
        novelProjectService.update(id, req);
        return Result.success();
    }

    @DeleteMapping("/my-projects/{id}")
    @RequiresPermission("novel:my-project:delete")
    public Result<Void> deleteMyProject(@PathVariable Long id) {
        requireUserId();
        NovelProjectDO o = projectMapper.selectById(id);
        ensureOwned(o, "项目", ResultCode.NOVEL_PROJECT_NOT_FOUND, ResultCode.NOVEL_PROJECT_ACCESS_DENIED);
        novelProjectService.delete(id);
        return Result.success();
    }

    // ───── 我的角色档案 ─────

    @PostMapping("/my-characters")
    @RequiresPermission("novel:my-character:create")
    public Result<Long> createMyCharacter(@Valid @RequestBody NovelCharacterCreateFormReq req) {
        requireUserId();
        return Result.success(novelCharacterService.create(req));
    }

    @GetMapping("/my-characters/{id}")
    @RequiresPermission("novel:my-character:list")
    public Result<NovelCharacterDO> getMyCharacter(@PathVariable Long id) {
        requireUserId();
        NovelCharacterDO o = characterMapper.selectById(id);
        ensureOwned(o, "角色", ResultCode.NOVEL_CHARACTER_NOT_FOUND, ResultCode.NOVEL_CHARACTER_ACCESS_DENIED);
        return Result.success(o);
    }

    @PutMapping("/my-characters/{id}")
    @RequiresPermission("novel:my-character:update")
    public Result<Void> updateMyCharacter(@PathVariable Long id,
                                          @Valid @RequestBody NovelCharacterUpdateFormReq req) {
        requireUserId();
        NovelCharacterDO o = characterMapper.selectById(id);
        ensureOwned(o, "角色", ResultCode.NOVEL_CHARACTER_NOT_FOUND, ResultCode.NOVEL_CHARACTER_ACCESS_DENIED);
        novelCharacterService.update(id, req);
        return Result.success();
    }

    @DeleteMapping("/my-characters/{id}")
    @RequiresPermission("novel:my-character:delete")
    public Result<Void> deleteMyCharacter(@PathVariable Long id) {
        requireUserId();
        NovelCharacterDO o = characterMapper.selectById(id);
        ensureOwned(o, "角色", ResultCode.NOVEL_CHARACTER_NOT_FOUND, ResultCode.NOVEL_CHARACTER_ACCESS_DENIED);
        novelCharacterService.delete(id);
        return Result.success();
    }

    // ───── 我的大纲 ─────

    @PostMapping("/my-outlines")
    @RequiresPermission("novel:my-outline:create")
    public Result<Long> createMyOutline(@Valid @RequestBody NovelOutlineCreateFormReq req) {
        requireUserId();
        return Result.success(novelOutlineService.create(req));
    }

    @GetMapping("/my-outlines/{id}")
    @RequiresPermission("novel:my-outline:list")
    public Result<NovelOutlineDO> getMyOutline(@PathVariable Long id) {
        requireUserId();
        NovelOutlineDO o = outlineMapper.selectById(id);
        ensureOwned(o, "大纲", ResultCode.NOVEL_OUTLINE_NOT_FOUND, ResultCode.NOVEL_OUTLINE_ACCESS_DENIED);
        return Result.success(o);
    }

    @PutMapping("/my-outlines/{id}")
    @RequiresPermission("novel:my-outline:update")
    public Result<Void> updateMyOutline(@PathVariable Long id,
                                       @Valid @RequestBody NovelOutlineUpdateFormReq req) {
        requireUserId();
        NovelOutlineDO o = outlineMapper.selectById(id);
        ensureOwned(o, "大纲", ResultCode.NOVEL_OUTLINE_NOT_FOUND, ResultCode.NOVEL_OUTLINE_ACCESS_DENIED);
        novelOutlineService.update(id, req);
        return Result.success();
    }

    @DeleteMapping("/my-outlines/{id}")
    @RequiresPermission("novel:my-outline:delete")
    public Result<Void> deleteMyOutline(@PathVariable Long id) {
        requireUserId();
        NovelOutlineDO o = outlineMapper.selectById(id);
        ensureOwned(o, "大纲", ResultCode.NOVEL_OUTLINE_NOT_FOUND, ResultCode.NOVEL_OUTLINE_ACCESS_DENIED);
        novelOutlineService.delete(id);
        return Result.success();
    }

    // ───── 我的章节（成品库） ─────

    @PostMapping("/my-chapters")
    @RequiresPermission("novel:my-chapter:create")
    public Result<Long> createMyChapter(@Valid @RequestBody NovelChapterCreateFormReq req) {
        requireUserId();
        return Result.success(novelChapterService.create(req));
    }

    @GetMapping("/my-chapters/{id}")
    @RequiresPermission("novel:my-chapter:list")
    public Result<NovelChapterDO> getMyChapter(@PathVariable Long id) {
        requireUserId();
        NovelChapterDO o = chapterMapper.selectById(id);
        ensureOwned(o, "章节", ResultCode.NOVEL_CHAPTER_NOT_FOUND, ResultCode.NOVEL_CHAPTER_ACCESS_DENIED);
        return Result.success(o);
    }

    @PutMapping("/my-chapters/{id}")
    @RequiresPermission("novel:my-chapter:update")
    public Result<Void> updateMyChapter(@PathVariable Long id,
                                       @Valid @RequestBody NovelChapterUpdateFormReq req) {
        requireUserId();
        NovelChapterDO o = chapterMapper.selectById(id);
        ensureOwned(o, "章节", ResultCode.NOVEL_CHAPTER_NOT_FOUND, ResultCode.NOVEL_CHAPTER_ACCESS_DENIED);
        novelChapterService.update(id, req);
        return Result.success();
    }

    /**
     * P0 端到端主链路 (2026-08-14) 补：发布我的章节，状态 2/3 → 4。
     *
     * <p>权限校验由 Service 层做（created_by 校验），不在 Controller 重复查 DB，
     * 避免被 auth 级拦截器误判 userId。Service 会同时校验：
     * <ul>
     *   <li>章节是否存在（不存在 → 6004）</li>
     *   <li>当前 userId 是否 == createdBy（否 → 6309）</li>
     *   <li>当前 status 是否合法（否 → 6201）</li>
     * </ul>
     */
    @PostMapping("/my-chapters/{id}/publish")
    @RequiresPermission("novel:my-chapter:publish")
    public Result<Void> publishMyChapter(@PathVariable Long id) {
        Long userId = requireUserId();
        novelChapterService.publish(id, userId);
        return Result.success();
    }

    /**
     * P0 端到端主链路 (2026-08-14) 补：取消发布我的章节，状态 4 → 3。
     */
    @PostMapping("/my-chapters/{id}/unpublish")
    @RequiresPermission("novel:my-chapter:publish")
    public Result<Void> unpublishMyChapter(@PathVariable Long id) {
        Long userId = requireUserId();
        novelChapterService.unpublish(id, userId);
        return Result.success();
    }

    @DeleteMapping("/my-chapters/{id}")
    @RequiresPermission("novel:my-chapter:delete")
    public Result<Void> deleteMyChapter(@PathVariable Long id) {
        requireUserId();
        NovelChapterDO o = chapterMapper.selectById(id);
        ensureOwned(o, "章节", ResultCode.NOVEL_CHAPTER_NOT_FOUND, ResultCode.NOVEL_CHAPTER_ACCESS_DENIED);
        novelChapterService.delete(id);
        return Result.success();
    }

    // ───── 我的素材 ─────

    @PostMapping("/my-materials")
    @RequiresPermission("novel:my-material:create")
    public Result<Long> createMyMaterial(@Valid @RequestBody MaterialCreateFormReq req) {
        requireUserId();
        return Result.success(novelMaterialService.create(req));
    }

    @GetMapping("/my-materials/{id}")
    @RequiresPermission("novel:my-material:list")
    public Result<NovelMaterialDO> getMyMaterial(@PathVariable Long id) {
        requireUserId();
        NovelMaterialDO o = materialMapper.selectById(id);
        ensureOwned(o, "素材", ResultCode.NOVEL_MATERIAL_NOT_FOUND, ResultCode.NOVEL_MATERIAL_ACCESS_DENIED);
        return Result.success(o);
    }

    @PutMapping("/my-materials/{id}")
    @RequiresPermission("novel:my-material:update")
    public Result<Void> updateMyMaterial(@PathVariable Long id,
                                         @Valid @RequestBody MaterialUpdateFormReq req) {
        requireUserId();
        NovelMaterialDO o = materialMapper.selectById(id);
        ensureOwned(o, "素材", ResultCode.NOVEL_MATERIAL_NOT_FOUND, ResultCode.NOVEL_MATERIAL_ACCESS_DENIED);
        novelMaterialService.update(id, req);
        return Result.success();
    }

    @DeleteMapping("/my-materials/{id}")
    @RequiresPermission("novel:my-material:delete")
    public Result<Void> deleteMyMaterial(@PathVariable Long id) {
        requireUserId();
        NovelMaterialDO o = materialMapper.selectById(id);
        ensureOwned(o, "素材", ResultCode.NOVEL_MATERIAL_NOT_FOUND, ResultCode.NOVEL_MATERIAL_ACCESS_DENIED);
        novelMaterialService.delete(id);
        return Result.success();
    }

    // ───── 通用 helper：登录态 + created_by 强校验 ─────

    private Long requireUserId() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "未登录或 token 无效");
        }
        return userId;
    }

    /**
     * 校验实体存在 + 软删除状态 + created_by == currentUserId。
     * <p>三个业务错误码：notFound（62xx）/ accessDenied（63xx）/ deleted（默认按 notFound 处理）。
     */
    private <T extends com.zzdzz.common.persistence.entity.BaseAuditEntity> void ensureOwned(
            T entity, String entityName, ResultCode notFound, ResultCode accessDenied) {
        if (entity == null || entity.getDeleted() != null && entity.getDeleted() != 0) {
            throw new BizException(notFound, entityName + "不存在或已删除");
        }
        Long userId = UserContext.getUserId();
        // P0 修复 (2026-08-14): userId.toString().equals(Long) 永远 false（类型不匹配），
        // 之前所有 GET/PUT/DELETE 都被误判 6309。改用 Long.equals(Long)。
        if (userId == null || !userId.equals(entity.getCreatedBy())) {
            throw new BizException(accessDenied, "无权操作他人的" + entityName + "（当前 userId=" + userId + " 创建人=" + entity.getCreatedBy() + "）");
        }
    }
}