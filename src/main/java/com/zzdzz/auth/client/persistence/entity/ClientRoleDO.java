package com.zzdzz.auth.client.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户端角色 DO（对应 sys_client_role 表）。
 */
@Getter
@Setter
@TableName("sys_client_role")
public class ClientRoleDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String code;
    private String name;
    private String description;
    private Integer sortOrder;
    /** 业务字段：1=启用 0=禁用 */
    private Short status;
}