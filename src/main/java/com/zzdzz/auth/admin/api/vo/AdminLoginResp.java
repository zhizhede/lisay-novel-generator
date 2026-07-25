package com.zzdzz.auth.admin.api.vo;

import lombok.Value;

import java.util.List;

/**
 * 管理员登录响应。
 */
@Value
public class AdminLoginResp {
    String token;
    String refreshToken;
    String adminName;
    String userType; // 恒为 ADMIN
    List<String> roles;
}