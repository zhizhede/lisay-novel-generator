package com.zzdzz.common.util;

import cn.hutool.crypto.digest.BCrypt;
import com.zzdzz.common.config.RsaProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * PasswordUtil 单元测试。
 *
 * <p>覆盖：verify 只认 BCrypt、hash 永远 BCrypt、decryptInput 透传/null、
 * isEncryptEnabled 双开关逻辑。
 *
 * <p>关键修复：存储哈希（BCrypt）与传输加密（RSA）解耦——hash 永远 BCrypt，
 * verify 只接受 $2 开头的 BCrypt 哈希，历史明文一律拒绝。
 */
@DisplayName("PasswordUtil 密码工具")
class PasswordUtilTest {

    private RsaProperties rsaProps;
    private RsaUtil rsaUtil;
    private PasswordUtil passwordUtil;

    @BeforeEach
    void setUp() {
        rsaProps = mock(RsaProperties.class);
        rsaUtil = mock(RsaUtil.class);
        passwordUtil = new PasswordUtil(rsaProps, rsaUtil);
    }

    @Nested
    @DisplayName("verify 校验密码")
    class VerifyTests {

        @Test
        @DisplayName("BCrypt 哈希 + 正确明文 → true")
        void bcryptCorrect() {
            String hashed = BCrypt.hashpw("123456", BCrypt.gensalt(10));
            assertThat(passwordUtil.verify("123456", hashed)).isTrue();
        }

        @Test
        @DisplayName("BCrypt 哈希 + 错误明文 → false")
        void bcryptWrong() {
            String hashed = BCrypt.hashpw("123456", BCrypt.gensalt(10));
            assertThat(passwordUtil.verify("wrong-pwd", hashed)).isFalse();
        }

        @Test
        @DisplayName("BCrypt 哈希 + 损坏的 hash 格式 → false（不抛）")
        void bcryptCorruptedHash() {
            // 长度对但内容非法，BCrypt.checkpw 会抛 IllegalArgumentException
            assertThat(passwordUtil.verify("123456", "$2a$10$short")).isFalse();
        }

        @Test
        @DisplayName("$2a$ 路径正确走 BCrypt")
        void bcrypt2aPrefix() {
            String hashed = BCrypt.hashpw("abc", BCrypt.gensalt(10));
            // 确认 hutool 输出是 $2a$ 格式（兼容 stored.startsWith(\"$2\") 检测）
            assertThat(hashed).startsWith("$2");
            assertThat(passwordUtil.verify("abc", hashed)).isTrue();
            assertThat(passwordUtil.verify("xyz", hashed)).isFalse();
        }

        @Test
        @DisplayName("$2b$ 前缀（seed 里 admin/auditor 的哈希）→ 正确校验")
        void bcrypt2bPrefix() {
            // 对应 init-40-sys-bindings.sql 里 123456 的 $2b$ 哈希
            String seedHash = "$2b$10$HakK99RtyWbWGwB1TdCIv.tGaJnZHkNBdwGFiZ3aGFiA9DJ.7vdAa";
            assertThat(passwordUtil.verify("123456", seedHash)).isTrue();
            assertThat(passwordUtil.verify("wrong", seedHash)).isFalse();
        }

        @Test
        @DisplayName("历史明文存储 → 一律拒绝（杜绝明文回退漏洞）")
        void plaintextStoredRejected() {
            // 修复后不再对明文密码做 equals 回退，即使输入完全一致也拒绝
            assertThat(passwordUtil.verify("123456", "123456")).isFalse();
            assertThat(passwordUtil.verify("wrong", "123456")).isFalse();
        }

        @Test
        @DisplayName("不以 $2 开头（其他前缀/明文）→ 一律拒绝")
        void nonDollarPathRejected() {
            // 老系统其他前缀同样拒绝，不兜底 equals
            assertThat(passwordUtil.verify("abc", "abc")).isFalse();
            assertThat(passwordUtil.verify("abc", "xyz")).isFalse();
            assertThat(passwordUtil.verify("123456", "sha256:xxxx")).isFalse();
        }

        @Test
        @DisplayName("plain=null → false")
        void plainNull() {
            assertThat(passwordUtil.verify(null, "123456")).isFalse();
            assertThat(passwordUtil.verify(null, "$2a$10$abcdefgh")).isFalse();
        }

        @Test
        @DisplayName("stored=null → false")
        void storedNull() {
            assertThat(passwordUtil.verify("123456", null)).isFalse();
        }

        @Test
        @DisplayName("plain 与 stored 都 null → false")
        void bothNull() {
            assertThat(passwordUtil.verify(null, null)).isFalse();
        }
    }

    @Nested
    @DisplayName("hash 生成密码哈希")
    class HashTests {

        @Test
        @DisplayName("RSA 未启用 → 依然返回 BCrypt 哈希（不再明文存库）")
        void disabledStillBcrypt() {
            when(rsaProps.isEnabled()).thenReturn(false);
            when(rsaUtil.isReady()).thenReturn(false);
            String hashed = passwordUtil.hash("123456");
            assertThat(hashed).startsWith("$2");
            assertThat(BCrypt.checkpw("123456", hashed)).isTrue();
        }

        @Test
        @DisplayName("RSA 已启用 → 返回 BCrypt 哈希（$2 前缀）")
        void enabledReturnsBcrypt() {
            when(rsaProps.isEnabled()).thenReturn(true);
            when(rsaUtil.isReady()).thenReturn(true);
            String hashed = passwordUtil.hash("123456");
            assertThat(hashed).startsWith("$2");
            assertThat(BCrypt.checkpw("123456", hashed)).isTrue();
        }

        @Test
        @DisplayName("plain=null → null")
        void nullInput() {
            assertThat(passwordUtil.hash(null)).isNull();
        }
    }

    @Nested
    @DisplayName("decryptInput 处理请求密码")
    class DecryptInputTests {

        @Test
        @DisplayName("RSA 未启用 → 原样返回（透传明文）")
        void disabledPassThrough() {
            when(rsaProps.isEnabled()).thenReturn(false);
            when(rsaUtil.isReady()).thenReturn(false);
            assertThat(passwordUtil.decryptInput("raw-password")).isEqualTo("raw-password");
        }

        @Test
        @DisplayName("input=null → null（不抛）")
        void nullInput() {
            assertThat(passwordUtil.decryptInput(null)).isNull();
        }
    }

    @Nested
    @DisplayName("isEncryptEnabled 开关联动")
    class IsEnabledTests {

        @Test
        @DisplayName("RsaProperties 关 → false")
        void propsOff() {
            when(rsaProps.isEnabled()).thenReturn(false);
            when(rsaUtil.isReady()).thenReturn(true);
            assertThat(passwordUtil.isEncryptEnabled()).isFalse();
        }

        @Test
        @DisplayName("RsaProperties 开但 RsaUtil 未就绪 → false")
        void utilNotReady() {
            when(rsaProps.isEnabled()).thenReturn(true);
            when(rsaUtil.isReady()).thenReturn(false);
            assertThat(passwordUtil.isEncryptEnabled()).isFalse();
        }

        @Test
        @DisplayName("两者都开 → true")
        void bothOn() {
            when(rsaProps.isEnabled()).thenReturn(true);
            when(rsaUtil.isReady()).thenReturn(true);
            assertThat(passwordUtil.isEncryptEnabled()).isTrue();
        }
    }
}