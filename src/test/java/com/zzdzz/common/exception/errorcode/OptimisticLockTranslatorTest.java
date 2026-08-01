package com.zzdzz.common.exception.errorcode;

import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 修复测试 🐛 #2：OptimisticLockingFailureException → 3001 OPTIMISTIC_LOCK 映射。
 *
 * <p>修复前：被 {@code GlobalExceptionAdvice.@ExceptionHandler(Exception.class)} 兜底为
 * 3000 INTERNAL_ERROR，前端无法识别"重试一下就好"的语义。
 *
 * <p>修复后：通过 {@link OptimisticLockTranslator}（order=100）优先识别，
 * 在 {@link ErrorCodeTranslatorChain} 中第一个返回非 null 的 translator 胜出。
 *
 * <p>修复 commit：2fa7769（2026-07-30 重构基建抽象层）
 */
@DisplayName("修复 🐛 #2 - OptimisticLockTranslator 乐观锁异常映射")
class OptimisticLockTranslatorTest {

    private final OptimisticLockTranslator translator = new OptimisticLockTranslator();

    @Nested
    @DisplayName("mapToBizErrorCode 行为")
    class MapBehavior {

        @Test
        @DisplayName("直接 OptimisticLockingFailureException → 3001")
        void directOptimisticLockShouldMap3001() {
            OptimisticLockingFailureException ex = new OptimisticLockingFailureException("test");
            Integer code = translator.mapToBizErrorCode(ex);
            assertThat(code).isEqualTo(ResultCode.OPTIMISTIC_LOCK.getCode());
            assertThat(code).isEqualTo(3001);
        }

        @Test
        @DisplayName("OptimisticLockingFailureException 被 RuntimeException 包装 → 仍映射 3001（cause chain 穿透）")
        void wrappedOptimisticLockShouldMap3001() {
            OptimisticLockingFailureException root = new OptimisticLockingFailureException("real cause");
            RuntimeException wrapper = new RuntimeException("wrapped", root);
            Integer code = translator.mapToBizErrorCode(wrapper);
            assertThat(code).isEqualTo(3001);
        }

        @Test
        @DisplayName("OptimisticLockingFailureException 被深层 RuntimeException 包装 → 仍映射 3001")
        void deeplyWrappedOptimisticLockShouldMap3001() {
            // 真实场景：业务 Service 包一层 RuntimeException("章节保存失败", root)
            OptimisticLockingFailureException root = new OptimisticLockingFailureException("version mismatch");
            RuntimeException mid = new RuntimeException("章节保存失败", root);
            RuntimeException outer = new RuntimeException("Controller 业务异常", mid);
            Integer code = translator.mapToBizErrorCode(outer);
            assertThat(code).isEqualTo(3001);
        }

        @Test
        @DisplayName("非乐观锁异常 → null（交给下一个 translator）")
        void nonOptimisticLockShouldReturnNull() {
            IllegalArgumentException ex = new IllegalArgumentException("bad arg");
            Integer code = translator.mapToBizErrorCode(ex);
            assertThat(code).isNull();
        }

        @Test
        @DisplayName("名字含 OptimisticLock 的自定义异常（不是 Spring OptimisticLockingFailureException）→ null")
        void homonymExceptionShouldReturnNull() {
            // 防止"字符串相似导致误识别"
            class FakeOptimisticException extends RuntimeException {
                FakeOptimisticException() { super("fake"); }
            }
            Integer code = translator.mapToBizErrorCode(new FakeOptimisticException());
            assertThat(code).isNull();
        }

        @Test
        @DisplayName("null 输入 → null（防御性）")
        void nullInputShouldReturnNull() {
            // 虽然 ErrorCodeTranslatorChain 内部已 null-check，
            // translator 自己也要扛住 null 输入以保单测可独立跑
            Integer code = translator.mapToBizErrorCode(null);
            assertThat(code).isNull();
        }
    }

    @Nested
    @DisplayName("责任链顺序")
    class ChainOrder {

        @Test
        @DisplayName("getOrder = 100（确保 OptimisticLock 在 DataIntegrity(200) 之前识别）")
        void orderShouldBe100() {
            // DataIntegrityTranslator order=200（unique constraint → 4123 等）
            // 如果 OptimisticLockTranslator 排在 DataIntegrity 之后，
            // 当异常同时含 OLF + unique violation 元素时可能误映射到 4123
            assertThat(translator.getOrder()).isEqualTo(100);
        }
    }
}