package com.zzdzz.auth.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员用户实体（对应 sys_admin_user 表）
 */
@Data
@TableName("sys_admin_user")
public class AdminUser {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private String username;
    private String password;
    private String nickname;
    private String email;
    private String phone;
    private String avatar;
    /** 1=启用 0=禁用 */
    private Integer status;
    private LocalDateTime lastLoginTime;
    private String lastLoginIp;
    private Long createdBy;
    private LocalDateTime createdAt;
    private Long updatedBy;
    private LocalDateTime updatedAt;
    /** 逻辑删除 0=未删 1=已删 */
    private Integer deleted;
}
