package com.zzdzz.auth.admin.service;

import com.zzdzz.auth.admin.persistence.entity.AdminPermissionDO;
import com.zzdzz.auth.admin.persistence.entity.AdminRoleDO;
import com.zzdzz.auth.admin.persistence.entity.AdminUserRoleDO;
import com.zzdzz.auth.admin.persistence.mapper.AdminPermissionMapper;
import com.zzdzz.auth.admin.persistence.mapper.AdminRoleMapper;
import com.zzdzz.auth.admin.persistence.mapper.AdminRolePermissionMapper;
import com.zzdzz.auth.admin.persistence.mapper.AdminUserRoleMapper;
import com.zzdzz.common.context.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Admin 端"我"接口 service。
 *
 * <p>提供当前登录用户的基础信息 + 权限码列表（前端启动时拉一次缓存到 localStorage）。
 *
 * @author novel-generator
 * @since P4 D-14 续
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminMeService {

    private final AdminUserRoleMapper userRoleMapper;
    private final AdminRoleMapper roleMapper;
    private final AdminPermissionMapper permissionMapper;
    private final AdminRolePermissionMapper rolePermissionMapper;

    /**
     * 取当前登录用户所有启用的 admin 端权限码。
     *
     * <p>链路：UserContext.userId → sys_admin_user_role → roleIds → sys_admin_role_permission →
     * permissionIds → sys_admin_permission.code
     */
    public List<String> getMyPermissionCodes() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Collections.emptyList();
        }

        // 1. user_role → roleId 列表
        List<AdminUserRoleDO> userRoles = userRoleMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<AdminUserRoleDO>()
                        .eq("user_id", userId)
                        .eq("deleted", 0));
        if (userRoles.isEmpty()) {
            return Collections.emptyList();
        }

        // 2. role 表确认 status=1（有效）
        List<Long> roleIds = userRoles.stream().map(AdminUserRoleDO::getRoleId).toList();
        List<AdminRoleDO> roles = roleMapper.selectBatchIds(roleIds).stream()
                .filter(r -> r.getStatus() != null && r.getStatus() == 1 && r.getDeleted() != null && r.getDeleted() == 0)
                .toList();
        if (roles.isEmpty()) {
            return Collections.emptyList();
        }

        // 3. role_permission → permission_id（一次性查所有 role 的 perm_id）
        List<Long> activeRoleIds = roles.stream().map(AdminRoleDO::getId).toList();
        List<Long> permissionIds = rolePermissionMapper.selectPermissionIdsByRoleIds(activeRoleIds);
        if (permissionIds == null || permissionIds.isEmpty()) {
            return Collections.emptyList();
        }

        // 4. permission 表 → code
        List<AdminPermissionDO> permissions = permissionMapper.selectBatchIds(permissionIds).stream()
                .filter(p -> p.getStatus() != null && p.getStatus() == 1 && p.getDeleted() != null && p.getDeleted() == 0)
                .toList();

        // 5. 去重 + 返回 code 列表
        return permissions.stream()
                .map(AdminPermissionDO::getCode)
                .distinct()
                .sorted()
                .toList();
    }
}