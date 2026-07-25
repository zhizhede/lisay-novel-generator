package com.zzdzz.auth.admin.api.form;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * Admin 端登录请求。
 */
@Data
public class LoginReq {
    @NotBlank
    private String username;
    @NotBlank
    private String password;
}