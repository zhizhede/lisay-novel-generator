package com.zzdzz.common.util;

import cn.hutool.crypto.digest.BCrypt;
import com.zzdzz.common.config.RsaProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 密码工具：根据 {@code password.encrypt.enabled} 开关决定走 BCrypt 还是明文。
 *
 * <h3>三种工作模式</h3>
 * <ul>
 *   <li><b>RSA + BCrypt 模式</b>（{@code password.encrypt.enabled=true} 且密钥就绪）：
 *     <ul>
 *       <li>{@link #decryptInput} 用 RSA 私钥解密请求里的 base64 密码</li>
 *       <li>{@link #hash} 走 BCrypt</li>
 *       <li>{@link #verify} 自动检测：stored 以 {@code $2} 开头走 BCrypt.checkpw，否则明文比对</li>
 *     </ul>
 *   </li>
 *   <li><b>明文模式</b>（RSA 关 或 密钥未就绪）：
 *     <ul>
 *       <li>{@link #hash} 直接返回明文</li>
 *       <li>{@link #verify} 走 {@code String.equals}（或按 stored 格式自动检测 BCrypt）</li>
 *     </ul>
 *   </li>
 * </ul>
 *
 * <h3>verify 自动检测的兼容性设计</h3>
 * <p>历史遗留：早期 dev 环境可能存明文密码，生产环境升级后用 BCrypt。
 * verify 通过 {@code stored.startsWith("$2")} 自动判定，DB 升级期可平滑过渡。
 * 单元测试见 {@code PasswordUtilTest#VerifyTests}。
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
     * 把明文密码存库。
     * <ul>
     *   <li>enabled=false → 原样存（明文）</li>
     *   <li>enabled=true → BCrypt 哈希</li>
     * </ul>
     */
    public String hash(String plain) {
        if (plain == null) return null;
        if (!isEncryptEnabled()) return plain;
        return BCrypt.hashpw(plain, BCrypt.gensalt(10));
    }

    /**
     * 校验请求明文 vs 数据库存储。
     * <p>自动检测校验方式（与 RSA 开关解耦）：
     * <ul>
     *   <li>stored 以 {@code $2} 开头（{@code $2a$ / $2b$ / $2y$}）→ BCrypt.checkpw</li>
     *   <li>其他 → {@code String.equals}（兼容历史明文密码）</li>
     * </ul>
     * <p>这样设计的目的是让 dev/测试环境（明文）与生产环境（BCrypt）可平滑过渡。
     */
    public boolean verify(String plain, String stored) {
        if (plain == null || stored == null) return false;
        // BCrypt hash 格式：$2a$ / $2b$ / $2y$ 开头 → 自动用 BCrypt 校验（与 RSA 开关解耦）
        // 其他 → 明文比对（dev/测试环境，向后兼容）
        if (stored.startsWith("$2")) {
            try {
                return BCrypt.checkpw(plain, stored);
            } catch (Exception e) {
                return false;
            }
        }
        return plain.equals(stored);
    }

    /** 获取公钥 PEM（前端用）。RSA 未启用时返回 null。 */
    public String getPublicKeyPem() {
        return isEncryptEnabled() ? rsaUtil.getPublicKeyPem() : null;
    }
}
