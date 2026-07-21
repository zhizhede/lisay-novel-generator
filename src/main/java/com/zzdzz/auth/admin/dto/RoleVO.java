package com.zzdzz.auth.admin.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class RoleVO {
    private Long id;
    /** ADMIN 或 CLIENT */
    private String userType;
    private String code;
    private String name;
    private String description;
    private Integer sort;
    private Integer status;
    /** 该角色已绑定的权限 ID */
    private List<Long> permissionIds;
    /** 权限详情列表（仅在带 permissionDetails=true 时填充） */
    private List<PermissionVO> permissionDetails;
    private LocalDateTime createdAt;
}
