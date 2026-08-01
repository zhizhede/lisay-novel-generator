package com.zzdzz.common.exception.errorcode;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ErrorCodeTranslator 责任链修复测试。
 *
 * <p>修复目标 🐛 #2：让 OptimisticLockTranslator 优先于 DataIntegrityTranslator 识别 OLF，
 * 否则某些 SQL 异常可能误映射到 4123（unique constraint）而非 3001（乐观锁）。
 *
 * <p>修复 commit：2fa7769
 */
@DisplayName("修复 🐛 #2 - ErrorCodeTranslatorChain 责任链行为")
class ErrorCodeTranslatorChainTest {

    @Nested
    @DisplayName("mapToBizErrorCode 行为")
    class MapBehavior {

        @Test
        @DisplayName("按 order 升序串联，第一个返回非 null 的胜出")
        void firstNonNullWins() {
            ErrorCodeTranslator hi = stub(100, 7777);
            ErrorCodeTranslator mid = stub(200, 8888);
            ErrorCodeTranslator lo = stub(300, 9999);
            // 构造顺序故意打乱，验证内部按 order 排序
            ErrorCodeTranslatorChain chain = new ErrorCodeTranslatorChain(List.of(lo, hi, mid));

            // mid（order=200）能识别，但 hi（order=100）先跑，hi 的结果胜出
            assertThat(chain.mapToBizErrorCode(new RuntimeException("x"))).isEqualTo(7777);
        }

        @Test
        @DisplayName("所有 translator 返回 null → 责任链返回 null")
        void allNullShouldReturnNull() {
            ErrorCodeTranslator none1 = stub(100, null);
            ErrorCodeTranslator none2 = stub(200, null);
            ErrorCodeTranslatorChain chain = new ErrorCodeTranslatorChain(List.of(none1, none2));

            assertThat(chain.mapToBizErrorCode(new RuntimeException("x"))).isNull();
        }

        @Test
        @DisplayName("单个 translator 抛异常 → 不影响后续 translator（容错）")
        void singleTranslatorThrowingShouldNotBreakChain() {
            ErrorCodeTranslator broken = new ErrorCodeTranslator() {
                @Override public int getOrder() { return 100; }
                @Override public Integer mapToBizErrorCode(Throwable t) {
                    throw new IllegalStateException("boom");
                }
            };
            ErrorCodeTranslator ok = stub(200, 5555);
            ErrorCodeTranslatorChain chain = new ErrorCodeTranslatorChain(List.of(broken, ok));

            // broken 抛异常被吞掉，ok 继续执行
            assertThat(chain.mapToBizErrorCode(new RuntimeException("x"))).isEqualTo(5555);
        }

        @Test
        @DisplayName("null 输入 → null（防御性）")
        void nullInputShouldReturnNull() {
            ErrorCodeTranslator any = stub(100, 1234);
            ErrorCodeTranslatorChain chain = new ErrorCodeTranslatorChain(List.of(any));

            assertThat(chain.mapToBizErrorCode(null)).isNull();
        }

        @Test
        @DisplayName("空 translator 列表 → null")
        void emptyTranslatorListShouldReturnNull() {
            ErrorCodeTranslatorChain chain = new ErrorCodeTranslatorChain(List.of());
            assertThat(chain.mapToBizErrorCode(new RuntimeException("x"))).isNull();
        }
    }

    @Nested
    @DisplayName("修复关键场景")
    class BugFixScenario {

        @Test
        @DisplayName("OptimisticLockTranslator (100) 在 DataIntegrityTranslator (200) 之前识别 OLF")
        void optimisticLockShouldWinOverDataIntegrity() {
            // 这是修复 🐛 #2 的核心场景
            ErrorCodeTranslatorChain chain = new ErrorCodeTranslatorChain(List.of(
                new OptimisticLockTranslator(),
                new DataIntegrityTranslator()
            ));

            org.springframework.dao.OptimisticLockingFailureException ex =
                new org.springframework.dao.OptimisticLockingFailureException("version mismatch");
            // 修复后：返回 3001 OPTIMISTIC_LOCK
            assertThat(chain.mapToBizErrorCode(ex)).isEqualTo(3001);
        }

        @Test
        @DisplayName("OptimisticLock 被深层 RuntimeException 包装后仍能识别（与 OptimisticLockTranslatorTest 一致）")
        void wrappedOptimisticLockShouldStillMap3001() {
            ErrorCodeTranslatorChain chain = new ErrorCodeTranslatorChain(List.of(
                new OptimisticLockTranslator(),
                new DataIntegrityTranslator()
            ));

            org.springframework.dao.OptimisticLockingFailureException root =
                new org.springframework.dao.OptimisticLockingFailureException("real");
            RuntimeException wrapper = new RuntimeException("章节保存失败", root);
            assertThat(chain.mapToBizErrorCode(wrapper)).isEqualTo(3001);
        }
    }

    // ------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------

    private static ErrorCodeTranslator stub(int order, Integer mappedCode) {
        return new ErrorCodeTranslator() {
            @Override public int getOrder() { return order; }
            @Override public Integer mapToBizErrorCode(Throwable t) { return mappedCode; }
        };
    }
}