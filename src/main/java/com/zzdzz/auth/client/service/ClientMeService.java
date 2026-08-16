package com.zzdzz.auth.client.service;

import com.zzdzz.auth.shared.persistence.mapper.SysRolePermissionMapper;
import com.zzdzz.common.context.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Client Me 服务（[P3-2026-08-16] Phase 3 切到新表）。
 *
 * <p>替代老的 4 个 role/permission Mapper 调用（ClientUserRoleMapper +
 * ClientRoleMapper + ClientPermissionMapper + ClientRolePermissionMapper），
 * 合并到 1 次新表查询。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientMeService {

    private final SysRolePermissionMapper sysRolePermissionMapper;

    /**
     * 查当前用户的 permission codes（从 UserContext 自动取 userId）。
     *
     * <p>替代老 {@code ClientMeService.getMyPermissionCodes()}，查 4 张老表 → 查 2 张新表。
     */
    public Set<String> getMyPermissionCodes() {
        // [P3-2026-08-16 修复] roles 直接取 UserContext（登录时从老表 sys_client_role 查出、
        // JWT 已携带 ["USER"]），不再查新表 sys_user_role 的 +10000 偏移。新表 user_role
        // 因 migrate-26 §4b 未完整执行 + register() 未同步而缺失，导致 /me/permissions 恒为空。
        List<String> roleCodes = UserContext.getRoles();
        if (roleCodes == null || roleCodes.isEmpty()) {
            log.warn("[ClientMeService] UserContext.getRoles() 为空");
            return Set.of();
        }
        // role_codes → perm_codes（单次 SQL，跨 admin / client 端共享新表）
        List<String> permCodes = sysRolePermissionMapper.selectPermissionCodesByRoleCodes(roleCodes);
        return permCodes.stream().collect(Collectors.toSet());
    }
}