package com.zzdzz.ai.integration;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * SkillEngine 全局超时测试 —— <b>真实 DB + 真实状态机 + Mock LLM 慢响应</b>。
 *
 * <p>⚠️ 本测试至少 60s，加 {@code @Tag("slow")} 默认排除。
 * 单独跑：{@code mvn test -Dgroups=slow}
 */
@Tag("slow")
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/sql/test-skill-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Sql(scripts = "/sql/cleanup-test-data.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
@DisplayName("SkillEngine 全局超时（真实 DB）")
class SkillEngineTimeoutTest {

    @Autowired SkillEngine engine;
    @Autowired SkillRegistry registry;

    @MockBean LlmClient llmClient;

    @Test
    @DisplayName("60s 超时：慢 LLM 在超时阈值被中断")
    void shouldTimeoutAfter60Seconds() {
        registry.reloadAll();

        // Mock LLM 永久阻塞（70s > 60s）
        when(llmClient.chat(any(), any())).thenAnswer(inv -> {
            Thread.sleep(70_000);
            return null;
        });

        long start = System.currentTimeMillis();
        SkillResponse resp = engine.invoke(SkillRequest.builder()
                .skillCode("test.timeout")
                .userInput("hi")
                .vars(Map.of())
                .build());
        long latency = System.currentTimeMillis() - start;

        assertThat(latency).isBetween(58_000L, 65_000L);
        assertThat(resp.isSuccess()).isFalse();
        assertThat(resp.getErrorCode()).isEqualTo(4340);
        assertThat(resp.getErrorMessage()).contains("超时");
    }

    @Test
    @DisplayName("60s 超时常量存在且正确")
    void shouldHave60sTimeout() {
        assertThat(AiConstants.SKILL_GLOBAL_TIMEOUT_MILLIS).isEqualTo(60_000L);
    }
}