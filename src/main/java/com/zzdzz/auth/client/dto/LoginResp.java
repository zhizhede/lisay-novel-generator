package com.zzdzz.auth.client.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginResp {
    private String token;
    private String refreshToken;
    private Long userId;
    private String username;
    private String nickname;
    private String userType;
    private List<String> roles;
}
