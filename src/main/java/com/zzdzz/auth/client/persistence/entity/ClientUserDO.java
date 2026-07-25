package com.zzdzz.auth.client.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 客户端用户 DO（对应 sys_client_user 表）。
 */
@Getter
@Setter
@TableName("sys_client_user")
public class ClientUserDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String username;
    /** 业务字段：密码哈希（{@code password.encrypt.enabled=false} 时存明文；上线前切 BCrypt，见 docs/plans/p2/TODO-p2-now-execution.md §2 P2-SEC）*/
    private String passwordHash;
    private String nickname;
    private String email;
    private String phone;
    private String avatar;
    /** 业务字段：1=启用 0=禁用 */
    private Short status;
    private OffsetDateTime lastLoginTime;
    private String lastLoginIp;
}