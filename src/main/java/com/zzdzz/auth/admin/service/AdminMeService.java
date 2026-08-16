package com.zzdzz.auth.admin.service;

import com.zzdzz.auth.shared.persistence.mapper.SysRolePermissionMapper;
import com.zzdzz.auth.shared.persistence.mapper.SysUserRoleMapper;
import com.zzdzz.common.context.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Admin 端"我"接口 service（[P3-2026-08-16] Phase 3 切到新表）。
 *
 * <p>替代老的 4 个 Mapper 调用，跟 {@code ClientMeService} 共用新表。
 *
 * <p>注意：admin 端 userId 不偏移（老 sys_admin_user.id = 新 sys_user.id）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminMeService {

    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysRolePermissionMapper sysRolePermissionMapper;

    /**
     * 取当前登录用户所有启用的 permission codes（含 ADMIN + SHARED type，但前端只看 code 命名空间）。
     *
     * <p>链路：UserContext.userId → sys_user_role → roleCodes → sys_role_permission → permissionCodes
     */
    public List<String> getMyPermissionCodes() {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            return Collections.emptyList();
        }
        // 1. user_id → role_codes（admin 端 userId 不偏移）
        List<String> roleCodes = sysUserRoleMapper.selectRoleCodesByUserId(userId);
        if (roleCodes == null || roleCodes.isEmpty()) {
            return Collections.emptyList();
        }
        // 2. role_codes → perm_codes（单次 SQL，跨 admin / client 端共享新表）
        List<String> permCodes = sysRolePermissionMapper.selectPermissionCodesByRoleCodes(roleCodes);
        Set<String> uniqueSorted = permCodes.stream().collect(Collectors.toSet());
        return uniqueSorted.stream().sorted().collect(Collectors.toList());
    }
}