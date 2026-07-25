package com.zzdzz.auth.admin.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 管理员权限点 DO（对应 sys_admin_permission 表）。
 */
@Getter
@Setter
@TableName("sys_admin_permission")
public class AdminPermissionDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String code;
    private String name;
    /** 业务字段：1=启用 0=禁用 */
    private Short status;
}