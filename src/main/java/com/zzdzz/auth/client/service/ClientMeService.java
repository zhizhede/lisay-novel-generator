package com.zzdzz.auth.client.service;

import com.zzdzz.auth.client.persistence.entity.ClientPermissionDO;
import com.zzdzz.auth.client.persistence.entity.ClientRoleDO;
import com.zzdzz.auth.client.persistence.entity.ClientUserRoleDO;
import com.zzdzz.auth.client.persistence.mapper.ClientPermissionMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientRolePermissionMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientUserRoleMapper;
import com.zzdzz.common.context.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;

/**
 * Client 端"我"接口 service。
 *
 * @author novel-generator
 * @since P4 D-14
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientMeService {

    private final ClientUserRoleMapper userRoleMapper;
    private final ClientRoleMapper roleMapper;
    private final ClientPermissionMapper permissionMapper;
    private final ClientRolePermissionMapper rolePermissionMapper;

    public List<String> getMyPermissionCodes() {
        Long userId = UserContext.getUserId();
        if (userId == null) return Collections.emptyList();

        List<ClientUserRoleDO> userRoles = userRoleMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<ClientUserRoleDO>()
                        .eq("user_id", userId)
                        .eq("deleted", 0));
        if (userRoles.isEmpty()) return Collections.emptyList();

        List<Long> roleIds = userRoles.stream().map(ClientUserRoleDO::getRoleId).toList();
        List<ClientRoleDO> roles = roleMapper.selectBatchIds(roleIds).stream()
                .filter(r -> r.getStatus() != null && r.getStatus() == 1
                        && r.getDeleted() != null && r.getDeleted() == 0)
                .toList();
        if (roles.isEmpty()) return Collections.emptyList();

        List<Long> activeRoleIds = roles.stream().map(ClientRoleDO::getId).toList();
        List<Long> permissionIds = rolePermissionMapper.selectPermissionIdsByRoleIds(activeRoleIds);
        if (permissionIds == null || permissionIds.isEmpty()) return Collections.emptyList();

        List<ClientPermissionDO> permissions = permissionMapper.selectBatchIds(permissionIds).stream()
                .filter(p -> p.getStatus() != null && p.getStatus() == 1
                        && p.getDeleted() != null && p.getDeleted() == 0)
                .toList();

        return permissions.stream().map(ClientPermissionDO::getCode).distinct().sorted().toList();
    }
}