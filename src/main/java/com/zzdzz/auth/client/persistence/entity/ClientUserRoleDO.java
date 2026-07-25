package com.zzdzz.auth.client.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 客户端用户-角色关联 DO（对应 sys_client_user_role 表）。
 */
@Getter
@Setter
@TableName("sys_client_user_role")
public class ClientUserRoleDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    private Long roleId;
    private Short status;
}