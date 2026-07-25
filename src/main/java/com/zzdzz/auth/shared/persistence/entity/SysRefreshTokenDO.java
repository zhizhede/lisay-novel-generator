package com.zzdzz.auth.shared.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 共享 Refresh Token DO（对应 sys_refresh_token 表，admin 与 client 共用）。
 *
 * <p>通过 {@code userType} 字段区分来源端（ADMIN / CLIENT）。
 *
 * <p>{@code revoked} 与 {@code deleted} 职责分离：
 * <ul>
 *   <li>{@code revoked}（业务字段，0=有效 1=已撤销）：登出/封禁/主动撤销</li>
 *   <li>{@code deleted}（基类审计字段）：与 {@code revoked} 互不冲突，用于审计追溯</li>
 * </ul>
 */
@Getter
@Setter
@TableName("sys_refresh_token")
public class SysRefreshTokenDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    /** 用户类型：ADMIN / CLIENT */
    private String userType;
    private String token;
    private String device;
    private String ip;
    private OffsetDateTime expiresAt;
    /** 业务字段：撤销 token，0=有效 1=已撤销 */
    private Short revoked;
    /** 业务字段：1=启用 0=禁用（与 revoked/deleted 三独立） */
    private Short status;
}