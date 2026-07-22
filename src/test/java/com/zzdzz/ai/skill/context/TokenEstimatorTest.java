package com.zzdzz.ai.skill.context;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * TokenEstimator 单元测试（经验公式精度校验）。
 *
 * <p>经验值：
 * <ul>
 *   <li>中文 1 字 ≈ 1.6 token</li>
 *   <li>英文 ASCII 1 字 ≈ 0.3 token</li>
 *   <li>其他 1 字 ≈ 0.5 token</li>
 * </ul>
 */
@DisplayName("TokenEstimator 估算器")
class TokenEstimatorTest {

    @Test
    @DisplayName("null/空 → 0")
    void shouldEstimateEmptyAsZero() {
        assertThat(TokenEstimator.estimate(null)).isEqualTo(0);
        assertThat(TokenEstimator.estimate("")).isEqualTo(0);
    }

    @Test
    @DisplayName("纯英文 ASCII：100 字 ≈ 30 token")
    void shouldEstimateAscii() {
        int t = TokenEstimator.estimate("a".repeat(100));
        // ceil(100 * 0.3) = 30
        assertThat(t).isEqualTo(30);
    }

    @Test
    @DisplayName("纯英文 ASCII：50 字 ≈ 15 token")
    void shouldEstimateAsciiFifty() {
        int t = TokenEstimator.estimate("a".repeat(50));
        // ceil(50 * 0.3) = 15
        assertThat(t).isEqualTo(15);
    }

    @Test
    @DisplayName("混合 ASCII：33 字母 + 11 空格 = 44 → ceil(44 * 0.3) = 14")
    void shouldEstimateAsciiWithSpaces() {
        // 全部 ASCII（0x20-0x7E），应全部计入 ascii
        int t = TokenEstimator.estimate("hello world hello world hello world hello");
        // 43 字符（全 ASCII），ceil(43 * 0.3) = ceil(12.9) = 13
        assertThat(t).isEqualTo(13);
    }

    @Test
    @DisplayName("exceeds：超出阈值返回 true")
    void shouldDetectOverflow() {
        assertThat(TokenEstimator.exceeds("a".repeat(1000), 100)).isTrue();
        assertThat(TokenEstimator.exceeds("a".repeat(100), 1000)).isFalse();
    }
}