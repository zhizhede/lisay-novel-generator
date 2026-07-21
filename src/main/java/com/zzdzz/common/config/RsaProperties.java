package com.zzdzz.common.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RSA 加密配置
 *
 * <pre>
 * password:
 *   encrypt:
 *     enabled: true       # 是否启用 RSA 加密
 *     private-key: |       # PEM 格式私钥
 *       -----BEGIN PRIVATE KEY-----
 *       xxxxx
 *       -----END PRIVATE KEY-----
 *     public-key: |        # PEM 格式公钥
 *       -----BEGIN PUBLIC KEY-----
 *       xxxxx
 *       -----END PUBLIC KEY-----
 * </pre>
 */
@Data
@ConfigurationProperties(prefix = "password.encrypt")
public class RsaProperties {

    /** 是否启用 RSA 加密传输 */
    private boolean enabled = false;

    /** 私钥（PEM 格式） */
    private String privateKey;

    /** 公钥（PEM 格式） */
    private String publicKey;
}