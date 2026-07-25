package com.zzdzz.auth.admin.persistence.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.zzdzz.common.persistence.entity.BaseAuditEntity;
import lombok.Getter;
import lombok.Setter;

import java.time.OffsetDateTime;

/**
 * 管理员用户 DO（对应 sys_admin_user 表，Data Object 命名）。
 *
 * <p>继承 {@link BaseAuditEntity} 获得 5 个公共审计字段（{@code createTime/updateTime/deleted/createdBy/updatedBy}）。
 * {@code status} 字段由本类按业务语义声明（1=启用 0=禁用），不进基类。
 *
 * <p>Lombok：{@code @Getter} 继承自基类（业务字段 + 基类 5 字段都有 getter），
 * {@code @Setter} 只为本类业务字段生成 setter（不影响基类 public final 字段）。
 */
@Getter
@Setter
@TableName("sys_admin_user")
public class AdminUserDO extends BaseAuditEntity {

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