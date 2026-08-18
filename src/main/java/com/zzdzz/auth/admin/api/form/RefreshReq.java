package com.zzdzz.auth.admin.api.form;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 管理员刷新 token 请求。
 */
@Data
public class RefreshReq {
    @NotBlank
    private String refreshToken;
}
