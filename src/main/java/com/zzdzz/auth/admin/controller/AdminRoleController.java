package com.zzdzz.auth.admin.controller;

import com.zzdzz.auth.admin.api.form.RoleFormReq;
import com.zzdzz.auth.admin.api.vo.PermissionVO;
import com.zzdzz.auth.admin.api.vo.RoleVO;
import com.zzdzz.auth.admin.service.AdminRoleManageService;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.result.Result;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Admin 端角色管理：增删改查 admin 和 client 两边的角色 + 权限分配。
 */
@RestController
@RequestMapping("/api/admin/roles")
@RequiredArgsConstructor
public class AdminRoleController {

    private final AdminRoleManageService roleManageService;

    /** 列表 */
    @GetMapping
    @RequiresPermission("admin:role:list")
    public Result<PageResp<RoleVO>> list(
            @RequestParam String userType,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size) {
        return Result.success(roleManageService.listRoles(userType, keyword, current, size));
    }

    /** 详情（带权限详情） */
    @GetMapping("/{userType}/{id}")
    @RequiresPermission("admin:role:list")
    public Result<RoleVO> get(@PathVariable String userType, @PathVariable Long id) {
        return Result.success(roleManageService.getRole(userType, id, true));
    }

    /** 创建 */
    @PostMapping
    @RequiresPermission("admin:role:create")
    public Result<Long> create(@Valid @RequestBody RoleFormReq req) {
        return Result.success(roleManageService.createRole(req));
    }

    /** 更新 */
    @PutMapping("/{userType}/{id}")
    @RequiresPermission("admin:role:update")
    public Result<Void> update(@PathVariable String userType, @PathVariable Long id,
                                @Valid @RequestBody RoleFormReq req) {
        roleManageService.updateRole(userType, id, req);
        return Result.success();
    }

    /** 删除 */
    @DeleteMapping("/{userType}/{id}")
    @RequiresPermission("admin:role:delete")
    public Result<Void> delete(@PathVariable String userType, @PathVariable Long id) {
        roleManageService.deleteRole(userType, id);
        return Result.success();
    }

    /** 分配权限（覆盖式） */
    @PutMapping("/{userType}/{id}/permissions")
    @RequiresPermission("admin:role:assign-permission")
    public Result<Void> assignPermissions(@PathVariable String userType, @PathVariable Long id,
                                            @RequestBody List<Long> permissionIds) {
        roleManageService.assignPermissions(userType, id, permissionIds);
        return Result.success();
    }

    /** 列出所有可用权限（用于分配时多选） */
    @GetMapping("/permissions")
    @RequiresPermission("admin:role:list")
    public Result<List<PermissionVO>> listPermissions(@RequestParam String userType) {
        return Result.success(roleManageService.listPermissions(userType));
    }
}
