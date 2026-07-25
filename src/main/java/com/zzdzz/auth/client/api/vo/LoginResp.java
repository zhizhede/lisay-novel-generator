package com.zzdzz.auth.client.api.vo;

import lombok.Value;

import java.util.List;

/**
 * 客户端登录响应。
 */
@Value
public class LoginResp {
    String token;
    String refreshToken;
    Long userId;
    String username;
    String nickname;
    String userType;
    List<String> roles;
}