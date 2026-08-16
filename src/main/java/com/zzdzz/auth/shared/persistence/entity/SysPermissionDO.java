package com.zzdzz.auth.shared.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 共享权限码 DO（对应 sys_permission 表，P3 RBAC v2 重构）。
 *
 * <p>[P3-2026-08-16] 替代 admin / client 两套权限表，code 共享命名空间（决策 C）。
 * 共享 code（如 {@code novel:parser:*}）只保留 1 行，{@code type='SHARED'} 由 admin 那行代行。
 *
 * <p>Phase 1 只创建 DO + Mapper，Phase 2 才在 PermissionAspect 中启用。
 */
@Getter
@Setter
@TableName("sys_permission")
public class SysPermissionDO extends BaseAuditEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String code;
    private String name;
    /** ADMIN / CLIENT / SHARED — 共享 code 标记为 SHARED */
    private String type;
    private String description;
    /** 业务字段：1=启用 0=禁用 */
    private Short status;
}