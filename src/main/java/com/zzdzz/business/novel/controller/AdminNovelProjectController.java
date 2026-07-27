package com.zzdzz.business.novel.controller;

import com.zzdzz.business.novel.api.dto.NovelProjectQueryDTO;
import com.zzdzz.business.novel.api.form.NovelProjectCreateFormReq;
import com.zzdzz.business.novel.api.form.NovelProjectUpdateFormReq;
import com.zzdzz.business.novel.api.vo.NovelProjectDetailVO;
import com.zzdzz.business.novel.api.vo.NovelProjectListVO;
import com.zzdzz.business.novel.service.NovelProjectService;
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
 * Admin 端小说项目 Controller（业务侧 §3 ①，5 个 CRUD 端点）。
 *
 * <p>所有端点需 {@code admin:novel:project:*} 权限（详见 init-110-novel-permissions.sql）。
 *
 * <p>按 §3.2.6 PR 自检清单：Controller 入参只允许 VO / FormReq / QueryDTO / DetailDTO，
 * 禁止接收 DO / Entity。
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/novel/projects")
@RequiredArgsConstructor
public class AdminNovelProjectController {

    private final NovelProjectService projectService;

    /** 列表（分页 + 关键词 + 状态过滤）。 */
    @GetMapping
    @RequiresPermission("novel:project:list")
    public Result<PageResp<NovelProjectListVO>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Short status,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "20") Long size) {
        NovelProjectQueryDTO query = NovelProjectQueryDTO.builder()
                .keyword(keyword)
                .status(status)
                .current(current)
                .size(size)
                .build();
        return Result.success(projectService.list(query));
    }

    /** 详情。{@code novel:project:get} 复用 list 权限码（init-110-novel-permissions.sql 未单独定义 get）。 */
    @GetMapping("/{id}")
    @RequiresPermission("novel:project:list")
    public Result<NovelProjectDetailVO> get(@PathVariable Long id) {
        return Result.success(projectService.get(id));
    }

    /** 创建。code 唯一性由 DB 索引保证。 */
    @PostMapping
    @RequiresPermission("novel:project:create")
    public Result<Long> create(@Valid @RequestBody NovelProjectCreateFormReq form) {
        return Result.success(projectService.create(form));
    }

    /** 更新（乐观锁自动生效）。 */
    @PutMapping("/{id}")
    @RequiresPermission("novel:project:update")
    public Result<Void> update(@PathVariable Long id, @Valid @RequestBody NovelProjectUpdateFormReq form) {
        projectService.update(id, form);
        return Result.success();
    }

    /** 软删除（{@code deleted=1}）。已发布项目不可删除。 */
    @DeleteMapping("/{id}")
    @RequiresPermission("novel:project:delete")
    public Result<Void> delete(@PathVariable Long id) {
        projectService.delete(id);
        return Result.success();
    }
}