package com.zzdzz.auth.admin.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 管理员权限点实体（对应 sys_admin_permission 表）
 */
@Data
@TableName("sys_admin_permission")
public class AdminPermission {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    /** 权限编码：admin:user:list */
    private String code;
    private String name;
    private Integer status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
}
