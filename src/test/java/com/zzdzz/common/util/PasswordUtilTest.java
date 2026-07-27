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
 * <p>覆盖：verify 自动检测 BCrypt/明文、hash 明文/BCrypt 模式、
 * decryptInput 透传/null、isEncryptEnabled 双开关逻辑。
 *
 * <p>关键 bug 回归：verify 原本依赖 RSA 开关判断，RSA 关时强制明文比对，
 * 导致 BCrypt 哈希永远 fail。修复后改为 stored 以 $2 开头自动走 BCrypt。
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
        @DisplayName("明文存储 + 明文输入 → true")
        void plainMatch() {
            assertThat(passwordUtil.verify("123456", "123456")).isTrue();
        }

        @Test
        @DisplayName("明文存储 + 错误输入 → false")
        void plainMismatch() {
            assertThat(passwordUtil.verify("wrong", "123456")).isFalse();
        }

        @Test
        @DisplayName("不以 $2 开头的非明文 → 走明文 equals（容错）")
        void nonDollarPath() {
            // 老系统可能用其他前缀；按规约应升级，但 verify 兜底走 equals
            assertThat(passwordUtil.verify("abc", "abc")).isTrue();
            assertThat(passwordUtil.verify("abc", "xyz")).isFalse();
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
        @DisplayName("RSA 未启用 → 返回明文（dev/测试模式）")
        void disabledReturnsPlain() {
            when(rsaProps.isEnabled()).thenReturn(false);
            when(rsaUtil.isReady()).thenReturn(false);
            assertThat(passwordUtil.hash("123456")).isEqualTo("123456");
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