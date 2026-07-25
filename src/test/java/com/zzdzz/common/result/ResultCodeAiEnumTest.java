package com.zzdzz.common.result;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * P0 验收单测：ResultCode 4xxx AI 错误码扩展
 *
 * <p>关联文档：docs/plans/2026-07-22-ai-framework-design.md Part 2.4 / 铁律 13
 * <p>关联指南：docs/plans/2026-07-22-ai-framework-p0-implementation.md §P0.4
 */
@DisplayName("P0 验收 - ResultCode 4xxx AI 错误码扩展")
class ResultCodeAiEnumTest {

    @Nested
    @DisplayName("41xx AI 配置异常")
    class ConfigErrors {
        @Test
        @DisplayName("枚举 4100~4105 全部存在且无重号")
        void shouldHaveAllConfigCodes() {
            assertThat(ResultCode.AI_MODEL_NOT_SUPPORT.getCode()).isEqualTo(4100);
            assertThat(ResultCode.AI_SKILL_NOT_FOUND.getCode()).isEqualTo(4101);
            assertThat(ResultCode.AI_TOOL_NOT_IN_WHITELIST.getCode()).isEqualTo(4102);
            assertThat(ResultCode.AI_SKILL_DEF_INVALID.getCode()).isEqualTo(4103);
            assertThat(ResultCode.AI_TOOL_PERMISSION_DENIED.getCode()).isEqualTo(4104);
            assertThat(ResultCode.AI_TOOL_NOT_FOUND.getCode()).isEqualTo(4105);

            assertThat(ResultCode.AI_MODEL_NOT_SUPPORT.getMessage()).isNotBlank();
        }
    }

    @Nested
    @DisplayName("42xx AI 外部 IO 异常")
    class IoErrors {
        @Test
        @DisplayName("枚举 4200~4205 全部存在")
        void shouldHaveAllIoCodes() {
            assertThat(ResultCode.AI_LLM_CALL_FAILED.getCode()).isEqualTo(4200);
            assertThat(ResultCode.AI_LLM_BAD_REQUEST.getCode()).isEqualTo(4201);
            assertThat(ResultCode.AI_LLM_TIMEOUT_OR_5XX.getCode()).isEqualTo(4202);
            assertThat(ResultCode.AI_EMBEDDING_FAILED.getCode()).isEqualTo(4203);
            assertThat(ResultCode.AI_RAG_RETRIEVE_FAILED.getCode()).isEqualTo(4204);
            assertThat(ResultCode.AI_LLM_CONTEXT_OVERFLOW.getCode()).isEqualTo(4205);

            // 4201 必须明确"不可重试"语义（业务侧用来关闭重试）
            assertThat(ResultCode.AI_LLM_BAD_REQUEST.getMessage()).contains("不可");
        }
    }

    @Nested
    @DisplayName("43xx AI 运行时异常")
    class RuntimeErrors {
        @Test
        @DisplayName("枚举 4300~4302 全部存在")
        void shouldHaveAllRuntimeCodes() {
            assertThat(ResultCode.AI_PROMPT_RENDER_FAILED.getCode()).isEqualTo(4300);
            assertThat(ResultCode.AI_TOOL_FATAL.getCode()).isEqualTo(4301);
            assertThat(ResultCode.AI_REACH_MAX_TOOL_LOOP.getCode()).isEqualTo(4302);
        }
    }

    @Nested
    @DisplayName("isAiError 区间判定")
    class IsAiError {
        @Test
        @DisplayName("所有 4xxx AI 错误码应返回 true")
        void shouldReturnTrueForAiCodes() {
            for (ResultCode rc : ResultCode.values()) {
                if (rc.getCode() >= 4100 && rc.getCode() <= 4399) {
                    assertThat(rc.isAiError())
                        .as("code=%d 应返回 true", rc.getCode())
                        .isTrue();
                }
            }
        }

        @Test
        @DisplayName("非 4xxx 错误码（0/1xxx/2xxx/3xxx）应返回 false")
        void shouldReturnFalseForNonAiCodes() {
            assertThat(ResultCode.SUCCESS.isAiError()).isFalse();
            assertThat(ResultCode.UNAUTHORIZED.isAiError()).isFalse();
            assertThat(ResultCode.BAD_REQUEST.isAiError()).isFalse();
            assertThat(ResultCode.DATA_NOT_FOUND.isAiError()).isFalse();
            assertThat(ResultCode.INTERNAL_ERROR.isAiError()).isFalse();
        }

        @Test
        @DisplayName("边界值：4099 与 4400 应返回 false（防止区间漂移）")
        void shouldHandleBoundary() {
            assertThat(ResultCode.SUCCESS.isAiError()).isFalse(); // 0
            // 4xxx 区间左闭右开 = [4100, 4400)
            // 验证全枚举无任何 code 落在 [4099, 4100) ∪ [4400, 4401)
            for (ResultCode rc : ResultCode.values()) {
                int c = rc.getCode();
                if ((c >= 4000 && c < 4100) || (c >= 4400 && c < 5000)) {
                    assertThat(rc.isAiError())
                        .as("code=%d 落在 AI 边界外却返回 true", c)
                        .isFalse();
                }
            }
        }
    }

    @Nested
    @DisplayName("铁律 #13: 4xxx 仅 AI 链路（无串号）")
    class IronLaw13 {
        @Test
        @DisplayName("所有 ResultCode.code 唯一")
        void shouldBeUnique() {
            Set<Integer> codes = new HashSet<>();
            for (ResultCode rc : ResultCode.values()) {
                assertThat(codes.add(rc.getCode()))
                    .as("code=%d 重复", rc.getCode())
                    .isTrue();
            }
        }

        @Test
        @DisplayName("4xxx 段位枚举数量 = 39 (P0 15 + P1 配置类 16 + P1 配置-CRUD 5 + P2-now 3)")
        void shouldHaveExactCount() {
            long count = Arrays.stream(ResultCode.values())
                .filter(rc -> rc.getCode() >= 4100 && rc.getCode() <= 4399)
                .count();
            // P0: 4100-4105 (6) + 4200-4205 (6) + 4300-4302 (3) = 15
            // P1 配置类: 4110-4115 (6) + 4210-4213 (4) + 4320 (1) + 4330-4333 (4) + 4340 (1) = 16
            // P1 配置-CRUD（DB 化时补）: 4120/4123/4124/4125/4126 = 5
            // P2-now (2026-07-26): 4127/4128/4129 = 3  (用户级私有 Model/Provider + 连通性测试)
            // 合计 39
            assertThat(count).isEqualTo(39);
        }
    }
}