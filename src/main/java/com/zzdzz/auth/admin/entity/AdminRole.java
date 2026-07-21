package com.zzdzz.auth.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员角色实体（对应 sys_admin_role 表）
 */
@Data
@TableName("sys_admin_role")
public class AdminRole {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /** 角色编码：SUPER_ADMIN / ADMIN / AUDITOR */
    private String code;
    private String name;
    private String description;
    private Integer sort;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}
