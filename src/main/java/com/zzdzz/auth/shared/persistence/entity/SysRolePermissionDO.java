package com.zzdzz.auth.shared.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 共享角色-权限绑定 DO（对应 sys_role_permission 表，P3 RBAC v2 重构）。
 *
 * <p>[P3-2026-08-16] 替代 admin / client 两套 role_permission 表。
 * id 命名空间：admin [1, ∞) / client [100001, ∞)（+100000 偏移）。
 *
 * <p>Phase 1 只创建 DO + Mapper，Phase 2 才在 PermissionAspect 中启用。
 */
@Getter
@Setter
@TableName("sys_role_permission")
public class SysRolePermissionDO extends BaseAuditEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long roleId;
    private Long permissionId;
    /** 业务字段：1=启用 0=禁用（中间表保留） */
    private Short status;
}