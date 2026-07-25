package com.zzdzz.auth.admin.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 管理员角色-权限关联 DO（对应 sys_admin_role_permission 表）。
 */
@Getter
@Setter
@TableName("sys_admin_role_permission")
public class AdminRolePermissionDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long roleId;
    private Long permissionId;
    /** 业务字段：1=启用 0=禁用（中间表保留） */
    private Short status;
}