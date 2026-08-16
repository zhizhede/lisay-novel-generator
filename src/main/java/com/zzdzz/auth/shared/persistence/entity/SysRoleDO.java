package com.zzdzz.auth.shared.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 共享角色 DO（对应 sys_role 表，P3 RBAC v2 重构）。
 *
 * <p>[P3-2026-08-16] 替代 admin / client 两套角色表，code 共享命名空间（决策 C）。
 * user_type 列区分 ADMIN/CLIENT/SHARED 端归属。
 *
 * <p>Phase 1 只创建 DO + Mapper，Phase 2 才在 PermissionAspect 中启用。
 */
@Getter
@Setter
@TableName("sys_role")
public class SysRoleDO extends BaseAuditEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    private String description;
    /** ADMIN / CLIENT / SHARED — 端归属 */
    private String userType;
    private Integer sortOrder;
    /** 业务字段：1=启用 0=禁用 */
    private Short status;
}