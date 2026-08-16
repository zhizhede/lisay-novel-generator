package com.zzdzz.common.util;

import cn.hutool.crypto.digest.BCrypt;
import com.zzdzz.common.config.RsaProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 密码工具：传输加密（RSA）与存储哈希（BCrypt）两个维度解耦。
 *
 * <h3>两个独立维度</h3>
 * <ul>
 *   <li><b>存储哈希（BCrypt）</b>：永远启用，与任何开关无关。
 *     {@link #hash} 始终返回 BCrypt 哈希，{@link #verify} 只接受 BCrypt 哈希。
 *     数据库永不落明文，杜绝 {@code encrypt.enabled=false} 时明文入库的隐患。</li>
 *   <li><b>传输加密（RSA）</b>：只影响 {@link #decryptInput}——请求里的密码
 *     是否需要先用私钥解密。开关 {@code password.encrypt.enabled} 关闭时前端发明文，
 *     开启时前端先 GET 公钥再 JSEncrypt 加密。</li>
 * </ul>
 *
 * <h3>verify 只认 BCrypt</h3>
 * <p>stored 必须以 {@code $2a$ / $2b$ / $2y$} 开头才校验，否则一律拒绝。
 * 不再对历史明文密码做 {@code String.equals} 回退——明文回退本身就是绕过哈希的漏洞入口。
 *
 * <h3>前端配合</h3>
 * <ul>
 *   <li>RSA 关：直接发明文密码到后端</li>
 *   <li>RSA 开：先 GET /api/auth/public-key 拿公钥 → JSEncrypt 加密 → base64 字符串作为 password 字段</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public final class PasswordUtil {

    private final RsaProperties rsaProps;
    private final RsaUtil rsaUtil;

    /**
     * 是否启用了 RSA 加密
     */
    public boolean isEncryptEnabled() {
        return rsaProps.isEnabled() && rsaUtil.isReady();
    }

    /**
     * 把请求里传进来的 password 处理成最终明文。
     * <ul>
     *   <li>enabled=false → 原样返回</li>
     *   <li>enabled=true → RSA 解密</li>
     * </ul>
     */
    public String decryptInput(String input) {
        if (input == null) return null;
        if (!isEncryptEnabled()) return input;
        return rsaUtil.decrypt(input);
    }

    /**
     * 把明文密码哈希后存库。
     * <p>永远 BCrypt（与 RSA 开关解耦），数据库永不落明文。
     */
    public String hash(String plain) {
        if (plain == null) return null;
        return BCrypt.hashpw(plain, BCrypt.gensalt(10));
    }

    /**
     * 校验请求明文 vs 数据库存储。
     * <p>只接受 BCrypt 哈希（stored 以 {@code $2a$ / $2b$ / $2y$} 开头），
     * 其他一律返回 false——不再对历史明文密码做 equals 回退，杜绝明文回退漏洞。
     */
    public boolean verify(String plain, String stored) {
        if (plain == null || stored == null) return false;
        if (!stored.startsWith("$2")) {
            return false;
        }
        try {
            return BCrypt.checkpw(plain, stored);
        } catch (Exception e) {
            return false;
        }
    }

    /** 获取公钥 PEM（前端用）。RSA 未启用时返回 null。 */
    public String getPublicKeyPem() {
        return isEncryptEnabled() ? rsaUtil.getPublicKeyPem() : null;
    }
}
