package com.zzdzz.auth.shared.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 共享用户 DO（对应 sys_user 表，P3 RBAC v2 重构）。
 *
 * <p>[P3-2026-08-16] 替代 admin / client 两套用户表（{@code sys_admin_user} / {@code sys_client_user}），
 * 端维度由 {@code user_type} 列表达（ADMIN / CLIENT / SHARED），{@link com.zzdzz.common.context.UserContext}
 * 与 JWT 仍按单 userType 工作（决策 A）。
 *
 * <p>继承 {@link BaseAuditEntity} 获得 6 个公共字段（含乐观锁 {@code version}）。
 *
 * <p>Phase 2 才在 PermissionAspect / AuthInterceptor 中启用读写。
 * Phase 1 只创建 DO + Mapper，Java 代码不动。
 */
@Getter
@Setter
@TableName("sys_user")
public class SysUserDO extends BaseAuditEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String username;
    private String passwordHash;
    private String nickname;
    private String email;
    private String phone;
    private String avatar;
    /** 端维度：ADMIN / CLIENT / SHARED — URL 前缀决定能进哪个端（决策 A） */
    private String userType;
    /** 业务字段：1=启用 0=禁用 */
    private Short status;
    private OffsetDateTime lastLoginTime;
    private String lastLoginIp;
}