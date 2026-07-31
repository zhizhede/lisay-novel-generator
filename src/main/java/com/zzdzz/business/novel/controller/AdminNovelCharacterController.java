package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.dto.NovelCharacterQueryDTO;
import com.zzdzz.business.novel.api.form.NovelCharacterCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelCharacterUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelCharacterDetailVO;
import com.zzdzz.business.novel.api.vo.NovelCharacterListVO;
import com.zzdzz.business.novel.service.NovelCharacterService;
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
 * Admin 端角色 Controller（业务侧 §3 ③，5 个 CRUD 端点）。
 *
 * <p>所有端点需 {@code novel:character:*} 权限。
 *
 * <p>按 §3.2.6 PR 自检清单：Controller 入参只允许 VO / FormReq / QueryDTO / DetailDTO，
 * 禁止接收 DO / Entity。
 *
 * @author novel-generator
 * @since P3 Day 3.5 (2026-08-01)
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/novel/characters")
@RequiredArgsConstructor
public class AdminNovelCharacterController {

    private final NovelCharacterService characterService;

    /** 列表（分页 + 项目 + 类型 + 状态 + 关键词）。 */
    @GetMapping
    @RequiresPermission("novel:character:list")
    public Result<PageResp<NovelCharacterListVO>> list(
            @RequestParam(required = false) Long projectId,
            @RequestParam(required = false) Short characterType,
            @RequestParam(required = false) Short status,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        NovelCharacterQueryDTO query = NovelCharacterQueryDTO.builder()
                .projectId(projectId)
                .characterType(characterType)
                .status(status)
                .keyword(keyword)
                .current(current)
                .size(size)
                .build();
        return Result.success(characterService.list(query));
    }

    /** 详情。{@code novel:character:get} 复用 list 权限。 */
    @GetMapping("/{id}")
    @RequiresPermission("novel:character:list")
    public Result<NovelCharacterDetailVO> get(@PathVariable Long id) {
        return Result.success(characterService.get(id));
    }

    /** 创建。 */
    @PostMapping
    @RequiresPermission("novel:character:create")
    public Result<Long> create(@Valid @RequestBody NovelCharacterCreateFormReq form) {
        return Result.success(characterService.create(form));
    }

    /** 更新（乐观锁自动生效）。 */
    @PutMapping("/{id}")
    @RequiresPermission("novel:character:update")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody NovelCharacterUpdateFormReq form) {
        characterService.update(id, form);
        return Result.success();
    }

    /** 软删除。 */
    @DeleteMapping("/{id}")
    @RequiresPermission("novel:character:delete")
    public Result<Void> delete(@PathVariable Long id) {
        characterService.delete(id);
        return Result.success();
    }
}