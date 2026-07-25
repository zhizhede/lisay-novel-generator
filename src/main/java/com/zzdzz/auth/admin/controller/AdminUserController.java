package com.zzdzz.auth.admin.controller;

import com.zzdzz.auth.admin.api.form.UserFormReq;
import com.zzdzz.auth.admin.api.vo.ResetPasswordResp;
import com.zzdzz.auth.admin.api.vo.UserVO;
import com.zzdzz.auth.admin.service.AdminUserManageService;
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
 * Admin 端用户管理：增删改查 admin 和 client 两边的用户 + 角色分配。
 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserManageService userManageService;

    /** 列表（userType=ADMIN 或 CLIENT 必传） */
    @GetMapping
    @RequiresPermission("admin:user:list")
    public Result<PageResp<UserVO>> list(
            @RequestParam String userType,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            @RequestParam(defaultValue = "1") Long current,
            @RequestParam(defaultValue = "10") Long size) {
        return Result.success(userManageService.listUsers(userType, keyword, status, current, size));
    }

    /** 详情 */
    @GetMapping("/{userType}/{id}")
    @RequiresPermission("admin:user:list")
    public Result<UserVO> get(@PathVariable String userType, @PathVariable Long id) {
        return Result.success(userManageService.getUser(userType, id));
    }

    /** 创建 */
    @PostMapping
    @RequiresPermission("admin:user:create")
    public Result<Long> create(@Valid @RequestBody UserFormReq req) {
        return Result.success(userManageService.createUser(req));
    }

    /** 更新 */
    @PutMapping("/{userType}/{id}")
    @RequiresPermission("admin:user:update")
    public Result<Void> update(@PathVariable String userType, @PathVariable Long id,
                                @Valid @RequestBody UserFormReq req) {
        userManageService.updateUser(userType, id, req);
        return Result.success();
    }

    /** 启停 */
    @PutMapping("/{userType}/{id}/status")
    @RequiresPermission("admin:user:update")
    public Result<Void> updateStatus(@PathVariable String userType, @PathVariable Long id,
                                      @RequestParam Integer status) {
        userManageService.updateStatus(userType, id, status);
        return Result.success();
    }

    /** 重置密码 */
    @PostMapping("/{userType}/{id}/reset-password")
    @RequiresPermission("admin:user:reset-password")
    public Result<ResetPasswordResp> resetPassword(@PathVariable String userType, @PathVariable Long id) {
        return Result.success(userManageService.resetPassword(userType, id));
    }

    /** 删除 */
    @DeleteMapping("/{userType}/{id}")
    @RequiresPermission("admin:user:delete")
    public Result<Void> delete(@PathVariable String userType, @PathVariable Long id) {
        userManageService.deleteUser(userType, id);
        return Result.success();
    }

    /** 分配角色（覆盖式） */
    @PutMapping("/{userType}/{id}/roles")
    @RequiresPermission("admin:user:assign-role")
    public Result<Void> assignRoles(@PathVariable String userType, @PathVariable Long id,
                                     @RequestBody List<Long> roleIds) {
        userManageService.assignRoles(userType, id, roleIds);
        return Result.success();
    }
}
