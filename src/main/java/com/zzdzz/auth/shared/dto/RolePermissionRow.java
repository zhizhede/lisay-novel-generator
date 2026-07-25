package com.zzdzz.auth.shared.dto;

/**
 * 角色-权限码扁平行（admin / client 共用）。
 * <p>由 {@code AdminRolePermissionMapper} 与 {@code ClientRolePermissionMapper}
 * 加载，{@code PermissionAspect} 在启动期聚合进 ROLE_PERMISSIONS。
 *
 * @param roleCode 角色编码（如 SUPER_ADMIN / USER）
 * @param permCode 权限编码（如 admin:user:list / ai:model:test）
 */
public record RolePermissionRow(String roleCode, String permCode) {
}