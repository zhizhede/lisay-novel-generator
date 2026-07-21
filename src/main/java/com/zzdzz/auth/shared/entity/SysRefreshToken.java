package com.zzdzz.auth.shared.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 共享 Refresh Token 实体（admin 与 client 共用一张 sys_refresh_token 表）
 * <p>
 * 通过 user_type 字段区分来源端。
 */
@Data
@TableName("sys_refresh_token")
public class SysRefreshToken {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;
    private Long userId;
    /** 用户类型：ADMIN / CLIENT */
    private String userType;
    private String token;
    private String device;
    private String ip;
    private LocalDateTime expiresAt;
    /** 0=有效 1=已撤销 */
    private Integer revoked;
    private LocalDateTime createdAt;
}
