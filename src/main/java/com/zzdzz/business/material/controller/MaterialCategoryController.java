package com.zzdzz.business.material.controller;

import com.zzdzz.business.material.api.form.MaterialCategoryCreateFormReq;
import com.zzdzz.business.material.api.vo.MaterialCategoryVO;
import com.zzdzz.business.material.service.MaterialCategoryService;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.web.BaseController;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 素材分类 Controller。
 *
 * <p>继承 {@link BaseController}（2026-07-30 重构基建，强制规范）。
 *
 * <p>路径前缀：{@code /api/admin/material/category}（admin 端，V1 阶段）
 * V2 阶段按 userType 区分（/api/admin/... 和 /api/client/...）。
 */
@RestController
@RequestMapping("/api/admin/material/category")
@RequiredArgsConstructor
public class MaterialCategoryController extends BaseController {

    private final MaterialCategoryService service;

    /** 创建素材分类 */
    @PostMapping
    public Result<MaterialCategoryVO> create(@Valid @RequestBody MaterialCategoryCreateFormReq req) {
        return ok(service.create(req));
    }

    /** 按 id 查询 */
    @GetMapping("/{id}")
    public Result<MaterialCategoryVO> getById(@PathVariable Long id) {
        return ok(service.getById(id));
    }

    /** 列出所有分类 */
    @GetMapping
    public Result<List<MaterialCategoryVO>> listAll() {
        return ok(service.listAll());
    }

    /** 按 parentId 查子分类（parentId 缺省 = 根） */
    @GetMapping("/by-parent")
    public Result<List<MaterialCategoryVO>> listByParent(
            @RequestParam(required = false) Long parentId) {
        return ok(service.listByParent(parentId));
    }
}
