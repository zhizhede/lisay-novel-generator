package com.zzdzz.auth.shared.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 共享用户-角色绑定 DO（对应 sys_user_role 表，P3 RBAC v2 重构）。
 *
 * <p>[P3-2026-08-16] 替代 admin / client 两套 user_role 表。
 * id 命名空间：admin [1, ∞) / client [10001, ∞)。
 *
 * <p>Phase 1 只创建 DO + Mapper，Phase 2 才在 AuthInterceptor 中启用。
 */
@Getter
@Setter
@TableName("sys_user_role")
public class SysUserRoleDO extends BaseAuditEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private Long roleId;
    /** 业务字段：1=启用 0=禁用（中间表保留） */
    private Short status;
}