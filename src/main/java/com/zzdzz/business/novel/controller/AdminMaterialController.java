package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.form.MaterialCreateFormReq;
import com.zzdzz.business.novel.api.form.MaterialUpdateFormReq;
import com.zzdzz.business.novel.api.vo.MaterialDetailVO;
import com.zzdzz.business.novel.api.vo.MaterialListVO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialCategoryDO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialTagDO;
import com.zzdzz.business.novel.service.NovelMaterialCategoryService;
import com.zzdzz.business.novel.service.NovelMaterialCategoryService.MaterialCategoryTreeNode;
import com.zzdzz.business.novel.service.NovelMaterialService;
import com.zzdzz.business.novel.service.NovelMaterialTagService;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 素材库 Controller（业务侧素材库 · admin 域）。
 *
 * <p>端点：
 * <ul>
 *   <li>GET /api/admin/novel/material/list 素材分页列表</li>
 *   <li>GET /api/admin/novel/material/{id} 详情</li>
 *   <li>POST /api/admin/novel/material/create 创建</li>
 *   <li>PUT /api/admin/novel/material/{id} 更新</li>
 *   <li>DELETE /api/admin/novel/material/{id} 删除</li>
 *   <li>GET /api/admin/novel/material/category/all 全部 11 类目（顶层）</li>
 *   <li>GET /api/admin/novel/material/category/tree 分类树</li>
 *   <li>GET /api/admin/novel/material/tag/list 标签列表</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/admin/novel/material")
@RequiredArgsConstructor
public class AdminMaterialController {

    private final NovelMaterialService materialService;
    private final NovelMaterialCategoryService categoryService;
    private final NovelMaterialTagService tagService;

    // ===== 素材主表 =====

    @GetMapping("/list")
    public Result<PageResp<MaterialListVO>> list(@RequestParam(required = false) Integer pageNo,
                                                   @RequestParam(required = false) Integer pageSize,
                                                   @RequestParam(required = false) Long projectId,
                                                   @RequestParam(required = false) String type,
                                                   @RequestParam(required = false) String keyword,
                                                   @RequestParam(required = false) Short visibility) {
        return Result.success(materialService.list(pageNo, pageSize, projectId, type, keyword, visibility));
    }

    @GetMapping("/{id}")
    public Result<MaterialDetailVO> getDetail(@PathVariable Long id) {
        return Result.success(materialService.getDetail(id));
    }

    @PostMapping("/create")
    public Result<Long> create(@Valid @RequestBody MaterialCreateFormReq form) {
        return Result.success(materialService.create(form));
    }

    @PutMapping("/{id}")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody MaterialUpdateFormReq form) {
        materialService.update(id, form);
        return Result.success();
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        materialService.delete(id);
        return Result.success();
    }

    // ===== 分类 =====

    @GetMapping("/category/all")
    public Result<List<NovelMaterialCategoryDO>> listAllCategories() {
        return Result.success(categoryService.listAll());
    }

    @GetMapping("/category/tree")
    public Result<List<MaterialCategoryTreeNode>> listCategoryTree() {
        return Result.success(categoryService.listTree());
    }

    // ===== 标签 =====

    @GetMapping("/tag/list")
    public Result<List<NovelMaterialTagDO>> listTags(@RequestParam(required = false) Short scopeType) {
        return Result.success(tagService.listByScope(scopeType));
    }
}