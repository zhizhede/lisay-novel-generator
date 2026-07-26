package com.zzdzz.auth.admin.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 角色视图。
 */
@Value
@Builder(toBuilder = true)
public class RoleVO {
    Long id;
    /** ADMIN 或 CLIENT */
    String userType;
    String code;
    String name;
    String description;
    Integer sortOrder;
    Integer status;
    /** 该角色已绑定的权限 ID */
    List<Long> permissionIds;
    /** 权限详情列表（仅在带 permissionDetails=true 时填充） */
    List<PermissionVO> permissionDetails;
    OffsetDateTime createTime;
}