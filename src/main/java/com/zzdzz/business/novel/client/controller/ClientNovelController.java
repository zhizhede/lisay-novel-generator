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
import com.zzdzz.business.novel.api.vo.NovelChapterDetailVO;
import com.zzdzz.business.novel.api.vo.NovelChapterListVO;
import com.zzdzz.business.novel.api.vo.NovelCharacterDetailVO;
import com.zzdzz.business.novel.api.vo.NovelCharacterListVO;
import com.zzdzz.business.novel.api.vo.NovelOutlineDetailVO;
import com.zzdzz.business.novel.api.vo.NovelOutlineListVO;
import com.zzdzz.business.novel.api.vo.NovelProjectDetailVO;
import com.zzdzz.business.novel.api.vo.NovelProjectListVO;
import com.zzdzz.business.novel.api.vo.MaterialDetailVO;
import com.zzdzz.business.novel.api.vo.MaterialListVO;
import com.zzdzz.business.novel.api.vo.NovelChapterOutlineListVO;
import com.zzdzz.business.novel.service.NovelChapterOutlineService;
import com.zzdzz.business.novel.service.NovelChapterService;
import com.zzdzz.business.novel.service.NovelCharacterService;
import com.zzdzz.business.novel.service.NovelMaterialService;
import com.zzdzz.business.novel.service.NovelOutlineService;
import com.zzdzz.business.novel.service.NovelProjectService;
import com.zzdzz.business.novel.service.generation.StreamedGenerationService;
import com.zzdzz.common.annotation.RequireLogin;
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

    private final StreamedGenerationService streamedGenerationService;
    private final NovelProjectService novelProjectService;
    private final NovelCharacterService novelCharacterService;
    private final NovelOutlineService novelOutlineService;
    private final NovelChapterOutlineService novelChapterOutlineService;
    private final NovelChapterService novelChapterService;
    private final NovelMaterialService novelMaterialService;

    // ───── 我的项目库 ─────

    @GetMapping("/my-projects")
    @RequireLogin
    public Result<PageResp<NovelProjectListVO>> myProjects(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(novelProjectService.listByCreator(current, size));
    }

    @PostMapping("/my-projects/generate-stream")
    @RequireLogin
    public SseEmitter myProjectGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    // ───── 我的角色档案 ─────

    @GetMapping("/my-characters")
    @RequireLogin
    public Result<PageResp<NovelCharacterListVO>> myCharacters(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(novelCharacterService.listByCreator(current, size));
    }

    @PostMapping("/my-characters/generate-stream")
    @RequireLogin
    public SseEmitter myCharacterGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    // ───── 我的大纲 ─────

    @GetMapping("/my-outlines")
    @RequireLogin
    public Result<PageResp<NovelOutlineListVO>> myOutlines(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(novelOutlineService.listByCreator(current, size));
    }

    @PostMapping("/my-outlines/generate-stream")
    @RequireLogin
    public SseEmitter myOutlineGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    // ───── 我的细纲 ─────

    @GetMapping("/my-chapter-outlines")
    @RequireLogin
    public Result<PageResp<NovelChapterOutlineListVO>> myChapterOutlines(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(novelChapterOutlineService.listByCreator(current, size));
    }

    @PostMapping("/my-chapter-outlines/generate-stream")
    @RequireLogin
    public SseEmitter myChapterOutlineGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    @PostMapping("/my-chapter-outlines/resume-stream")
    @RequireLogin
    public SseEmitter myChapterOutlineResumeStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.resume(req);
    }

    // ───── 我的章节（成品库） ─────

    @GetMapping("/my-chapters")
    @RequireLogin
    public Result<PageResp<NovelChapterListVO>> myChapters(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(novelChapterService.listByCreator(current, size));
    }

    @PostMapping("/my-chapters/generate-stream")
    @RequireLogin
    public SseEmitter myChapterGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    @PostMapping("/my-chapters/resume-stream")
    @RequireLogin
    public SseEmitter myChapterResumeStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.resume(req);
    }

    // ───── 我的素材 ─────

    @GetMapping("/my-materials")
    @RequireLogin
    public Result<PageResp<MaterialListVO>> myMaterials(
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        return Result.success(novelMaterialService.listByCreator(current, size));
    }

    @PostMapping("/my-materials/generate-stream")
    @RequireLogin
    public SseEmitter myMaterialGenerateStream(@RequestBody GenerationStreamReq req) {
        return streamedGenerationService.generate(req);
    }

    // ════════════════════════════════════════════════════════════════════════════
    //  5 库 CRUD 端点（增 / 查 / 改 / 删，软删除 + created_by 强校验）
    // ════════════════════════════════════════════════════════════════════════════

    // ───── 我的项目库 ─────

    @PostMapping("/my-projects")
    @RequireLogin
    public Result<Long> createMyProject(@Valid @RequestBody NovelProjectCreateFormReq req) {
        requireUserId();  // 触发 AuditMetaObjectHandler 自动填 created_by
        return Result.success(novelProjectService.create(req));
    }

    @GetMapping("/my-projects/{id}")
    @RequireLogin
    public Result<NovelProjectDetailVO> getMyProject(@PathVariable Long id) {
        return Result.success(novelProjectService.getByCreator(id));
    }

    @PutMapping("/my-projects/{id}")
    @RequireLogin
    public Result<Void> updateMyProject(@PathVariable Long id,
                                       @Valid @RequestBody NovelProjectUpdateFormReq req) {
        novelProjectService.updateByCreator(id, req);
        return Result.success();
    }

    @DeleteMapping("/my-projects/{id}")
    @RequireLogin
    public Result<Void> deleteMyProject(@PathVariable Long id) {
        novelProjectService.deleteByCreator(id);
        return Result.success();
    }

    // ───── 我的角色档案 ─────

    @PostMapping("/my-characters")
    @RequireLogin
    public Result<Long> createMyCharacter(@Valid @RequestBody NovelCharacterCreateFormReq req) {
        requireUserId();
        return Result.success(novelCharacterService.create(req));
    }

    @GetMapping("/my-characters/{id}")
    @RequireLogin
    public Result<NovelCharacterDetailVO> getMyCharacter(@PathVariable Long id) {
        return Result.success(novelCharacterService.getByCreator(id));
    }

    @PutMapping("/my-characters/{id}")
    @RequireLogin
    public Result<Void> updateMyCharacter(@PathVariable Long id,
                                          @Valid @RequestBody NovelCharacterUpdateFormReq req) {
        novelCharacterService.updateByCreator(id, req);
        return Result.success();
    }

    @DeleteMapping("/my-characters/{id}")
    @RequireLogin
    public Result<Void> deleteMyCharacter(@PathVariable Long id) {
        novelCharacterService.deleteByCreator(id);
        return Result.success();
    }

    // ───── 我的大纲 ─────

    @PostMapping("/my-outlines")
    @RequireLogin
    public Result<Long> createMyOutline(@Valid @RequestBody NovelOutlineCreateFormReq req) {
        requireUserId();
        return Result.success(novelOutlineService.create(req));
    }

    @GetMapping("/my-outlines/{id}")
        @RequireLogin
        public Result<NovelOutlineDetailVO> getMyOutline(@PathVariable Long id) {
            return Result.success(novelOutlineService.getByCreator(id));
        }

        @PutMapping("/my-outlines/{id}")
        @RequireLogin
        public Result<Void> updateMyOutline(@PathVariable Long id,
                                            @Valid @RequestBody NovelOutlineUpdateFormReq req) {
            novelOutlineService.updateByCreator(id, req);
            return Result.success();
        }

        @DeleteMapping("/my-outlines/{id}")
        @RequireLogin
        public Result<Void> deleteMyOutline(@PathVariable Long id) {
            novelOutlineService.deleteByCreator(id);
            return Result.success();
        }

    // ───── 我的章节（成品库） ─────

    @PostMapping("/my-chapters")
    @RequireLogin
    public Result<Long> createMyChapter(@Valid @RequestBody NovelChapterCreateFormReq req) {
        requireUserId();
        return Result.success(novelChapterService.create(req));
    }

    @GetMapping("/my-chapters/{id}")
        @RequireLogin
        public Result<NovelChapterDetailVO> getMyChapter(@PathVariable Long id) {
            return Result.success(novelChapterService.getByCreator(id));
        }

        @PutMapping("/my-chapters/{id}")
        @RequireLogin
        public Result<Void> updateMyChapter(@PathVariable Long id,
                                            @Valid @RequestBody NovelChapterUpdateFormReq req) {
            novelChapterService.updateByCreator(id, req);
            return Result.success();
        }

        @DeleteMapping("/my-chapters/{id}")
        @RequireLogin
        public Result<Void> deleteMyChapter(@PathVariable Long id) {
            novelChapterService.deleteByCreator(id);
            return Result.success();
        }

    // ───── 我的素材 ─────

    @PostMapping("/my-materials")
    @RequireLogin
    public Result<Long> createMyMaterial(@Valid @RequestBody MaterialCreateFormReq req) {
        requireUserId();
        return Result.success(novelMaterialService.create(req));
    }

    @GetMapping("/my-materials/{id}")
    @RequireLogin
    public Result<MaterialDetailVO> getMyMaterial(@PathVariable Long id) {
        return Result.success(novelMaterialService.getByCreator(id));
    }

    @PutMapping("/my-materials/{id}")
    @RequireLogin
    public Result<Void> updateMyMaterial(@PathVariable Long id,
                                         @Valid @RequestBody MaterialUpdateFormReq req) {
        novelMaterialService.updateByCreator(id, req);
        return Result.success();
    }

    @DeleteMapping("/my-materials/{id}")
    @RequireLogin
    public Result<Void> deleteMyMaterial(@PathVariable Long id) {
        novelMaterialService.deleteByCreator(id);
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

}
  