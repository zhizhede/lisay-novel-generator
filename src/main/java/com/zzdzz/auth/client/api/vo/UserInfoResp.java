package com.zzdzz.auth.client.api.vo;

import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 客户端当前用户信息。
 */
@Value
@Builder(toBuilder = true)
public class UserInfoResp {
    Long id;
    String username;
    String nickname;
    String email;
    String avatar;
    List<String> roles;
}