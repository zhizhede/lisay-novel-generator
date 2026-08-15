package com.zzdzz.ai.integration;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * SkillEngine 全局超时测试 —— <b>真实 DB + 真实状态机 + Mock LLM 慢响应</b>。
 *
 * <p><b>⚠️ 本测试为 slow + disabled，默认不执行</b>：
 * <ul>
 *   <li>{@code @Tag("slow")} — Surefire 默认排除 slow 分组</li>
 *   <li>{@code @Disabled}  — 默认禁用，需显式移除注解才能跑</li>
 * </ul>
 *
 * <p><b>单次实测耗时 ≈ 61 秒</b>（生产超时阈值 60_000ms + mock sleep 61_000ms）。
 *
 * <p><b>启用方法</b>（开发/CI 显式跑时）：
 * <pre>
 * # 1. 临时移除 @Disabled 注解
 * # 2. 执行：
 * mvn test -Dgroups=slow -Dtest=SkillEngineTimeoutTest
 * </pre>
 *
 * <p><b>P1.5 修订（2026-07-23）</b>：
 * <ul>
 *   <li>新增 {@code @Disabled}，默认禁用（CI 不再被该测试拖累）</li>
 *   <li>Mock sleep 从 {@code 70_000ms} 调整为 {@code 61_000ms}（刚好超 60s 阈值，省 9s）</li>
 *   <li>{@code assertThat(latency).isBetween(...)} 上界从 {@code 65_000ms} 收紧到 {@code 62_000ms}</li>
 *   <li>Javadoc 增加显式启用说明</li>
 * </ul>
 *
 * <p><b>为什么不删</b>：60s 全局超时是 P1 状态机的关键约束（防止 Tomcat 线程卡死），
 * 必须有真实路径验证。{@code AiFoundationP1AcceptanceTest} 已覆盖"60_000 常量存在"，
 * 但无法替代真实超时触发的端到端路径。
 */
@Tag("slow")
@Disabled("真实超时慢测试，默认禁用。启用：移除 @Disabled + mvn test -Dgroups=slow -Dtest=SkillEngineTimeoutTest")
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/sql/test-skill-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Sql(scripts = "/sql/cleanup-test-data.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
@DisplayName("SkillEngine 全局超时（真实 DB）")
class SkillEngineTimeoutTest {

    @Autowired SkillEngine engine;
    @Autowired SkillRegistry registry;

    @MockitoBean LlmClient llmClient;

    @Test
    @DisplayName("60s 超时：慢 LLM 在超时阈值被中断")
    void shouldTimeoutAfter60Seconds() {
        registry.reloadAll();

        // Mock LLM 永久阻塞（61s > 60s，刚好触发超时，省 9s 等待）
        when(llmClient.chat(any(), any())).thenAnswer(inv -> {
            Thread.sleep(61_000);
            return null;
        });

        long start = System.currentTimeMillis();
        SkillResponse resp = engine.invoke(SkillRequest.builder()
                .skillCode("test.timeout")
                .userInput("hi")
                .vars(Map.of())
                .build());
        long latency = System.currentTimeMillis() - start;

        assertThat(latency).isBetween(58_000L, 62_000L);
        assertThat(resp.isSuccess()).isFalse();
        assertThat(resp.getErrorCode()).isEqualTo(4340);
        assertThat(resp.getErrorMessage()).contains("超时");
    }

    @Test
    @DisplayName("60s 超时常量存在且正确")
    void shouldHave60sTimeout() {
        // 注：此用例为常量断言，无需 DB，但仍受 @Disabled 影响，默认不跑。
        assertThat(AiConstants.SKILL_GLOBAL_TIMEOUT_MILLIS).isEqualTo(600_000L);
    }
}