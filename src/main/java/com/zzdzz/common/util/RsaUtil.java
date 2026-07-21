package com.zzdzz.common.util;

import com.zzdzz.common.config.RsaProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * RSA 工具：生成密钥对 / 加解密 / PEM 转换
 * <p>
 * 加密模式说明（推荐 2048-bit）：
 * <ul>
 *   <li>前端用公钥加密（PKCS1Padding 最佳，JSEncrypt 库默认支持）</li>
 *   <li>后端用私钥解密（Java 标准库）</li>
 *   <li>算法：RSA/ECB/PKCS1Padding（兼容 JSEncrypt）</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RsaUtil {

    private static final String ALGORITHM = "RSA";
    private static final String TRANSFORMATION = "RSA/ECB/PKCS1Padding";

    private final RsaProperties props;

    private PrivateKey privateKey;
    private PublicKey publicKey;

    @PostConstruct
    public void init() {
        if (!props.isEnabled()) {
            log.info("RSA 加密未启用，登录密码将明文传输");
            return;
        }
        if (!StringUtils.hasText(props.getPrivateKey()) || !StringUtils.hasText(props.getPublicKey())) {
            log.warn("RSA 已启用但未配置密钥对，请运行 RsaKeyGenerator 生成并填入 application.yml");
            return;
        }
        try {
            this.privateKey = loadPrivateKey(props.getPrivateKey());
            this.publicKey = loadPublicKey(props.getPublicKey());
            log.info("RSA 加密已启用，加载密钥对成功");
        } catch (Exception e) {
            log.error("RSA 密钥加载失败", e);
            throw new IllegalStateException("RSA 密钥加载失败", e);
        }
    }

    /** 检查是否就绪（开关开启 + 密钥已加载） */
    public boolean isReady() {
        return props.isEnabled() && privateKey != null && publicKey != null;
    }

    /**
     * 私钥解密（base64 字符串 → 明文）
     */
    public String decrypt(String encryptedBase64) {
        if (!isReady()) {
            throw new IllegalStateException("RSA 未就绪，请检查 password.encrypt.enabled 与密钥配置");
        }
        try {
            byte[] encrypted = Base64.getDecoder().decode(encryptedBase64);
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, privateKey);
            byte[] decrypted = cipher.doFinal(encrypted);
            return new String(decrypted);
        } catch (Exception e) {
            throw new RsaException("RSA 解密失败：" + e.getMessage(), e);
        }
    }

    /**
     * 公钥加密（明文 → base64 字符串）
     */
    public String encrypt(String plain) {
        if (!isReady()) {
            throw new IllegalStateException("RSA 未就绪");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, publicKey);
            byte[] encrypted = cipher.doFinal(plain.getBytes());
            return Base64.getEncoder().encodeToString(encrypted);
        } catch (Exception e) {
            throw new RsaException("RSA 加密失败：" + e.getMessage(), e);
        }
    }

    /** 获取 PEM 格式公钥（前端可直接使用） */
    public String getPublicKeyPem() {
        return props.getPublicKey();
    }

    // ============ PEM 解析 ============

    private PrivateKey loadPrivateKey(String pem) throws Exception {
        String content = pem
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", "");
        byte[] decoded = Base64.getDecoder().decode(content);
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(decoded);
        return KeyFactory.getInstance(ALGORITHM).generatePrivate(spec);
    }

    private PublicKey loadPublicKey(String pem) throws Exception {
        String content = pem
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s", "");
        byte[] decoded = Base64.getDecoder().decode(content);
        X509EncodedKeySpec spec = new X509EncodedKeySpec(decoded);
        return KeyFactory.getInstance(ALGORITHM).generatePublic(spec);
    }

    // ============ 静态方法：生成密钥对（供 RsaKeyGenerator 调用） ============

    /**
     * 生成 2048-bit RSA 密钥对，返回 PEM 格式字符串数组
     *
     * @return [privateKeyPem, publicKeyPem]
     */
    public static String[] generateKeyPair() throws Exception {
        KeyPairGenerator gen = KeyPairGenerator.getInstance(ALGORITHM);
        gen.initialize(2048);
        KeyPair pair = gen.generateKeyPair();

        String privatePem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(pair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----";

        String publicPem = "-----BEGIN PUBLIC KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(pair.getPublic().getEncoded())
                + "\n-----END PUBLIC KEY-----";

        return new String[]{privatePem, publicPem};
    }

    /** 自定义异常 */
    public static class RsaException extends RuntimeException {
        public RsaException(String msg, Throwable cause) {
            super(msg, cause);
        }
    }
}