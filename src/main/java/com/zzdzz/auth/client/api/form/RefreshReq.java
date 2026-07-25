package com.zzdzz.auth.client.api.form;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/**
 * 客户端刷新 token 请求。
 */
@Data
public class RefreshReq {
    @NotBlank
    private String refreshToken;
}