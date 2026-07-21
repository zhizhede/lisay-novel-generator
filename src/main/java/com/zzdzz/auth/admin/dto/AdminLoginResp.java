package com.zzdzz.auth.admin.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AdminLoginResp {
    private String token;
    private String refreshToken;
    private String adminName;
    private String userType; // 恒为 ADMIN
    private java.util.List<String> roles;
}
