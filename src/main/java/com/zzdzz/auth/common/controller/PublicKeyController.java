package com.zzdzz.auth.common.controller;

import com.zzdzz.common.util.PasswordUtil;
import com.zzdzz.common.result.Result;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 公钥接口（白名单，登录前调用）
 * <p>
 * 前端在 enabled=true 时调此接口拿公钥，用于 RSA 加密 password。
 */
@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class PublicKeyController {

    private final PasswordUtil passwordUtil;

    @GetMapping("/password-config")
    public Result<PasswordConfigResp> passwordConfig() {
        PasswordConfigResp resp = new PasswordConfigResp();
        resp.setEncryptEnabled(passwordUtil.isEncryptEnabled());
        resp.setPublicKey(passwordUtil.getPublicKeyPem());
        return Result.success(resp);
    }

    @Data
    public static class PasswordConfigResp {
        /** 是否启用 RSA 加密 */
        private boolean encryptEnabled;
        /** PEM 格式公钥（前端用 JSEncrypt 加密） */
        private String publicKey;
    }
}
