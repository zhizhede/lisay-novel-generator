package com.zzdzz.auth.admin.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 管理员-角色关联 DO（对应 sys_admin_user_role 表）。
 *
 * <p>中间表继承 {@link BaseAuditEntity}，按"数据不能物理删除"原则：
 * 业务上"取消关联"= 软删除标记（{@code deleted=1}），原 {@code adminUserRoleMapper.delete(...)}
 * 会自动转 {@code UPDATE ... SET deleted=1}。再次分配同一对 {@code (user_id, role_id)} 时
 * 通过 PostgreSQL partial unique index {@code uk_sys_admin_user_role_active ... WHERE deleted=0}
 * 避免冲突（详见 init-1）。
 */
@Getter
@Setter
@TableName("sys_admin_user_role")
public class AdminUserRoleDO extends BaseAuditEntity {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    private Long roleId;
    /** 业务字段：1=启用 0=禁用（中间表保留） */
    private Short status;
}