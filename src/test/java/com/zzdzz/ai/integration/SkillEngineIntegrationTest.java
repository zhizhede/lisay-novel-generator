package com.zzdzz.ai.integration;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.service.AiSkillDefinitionService;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.jdbc.Sql;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SkillEngine 集成测试 —— <b>真数据真 DB</b>。
 *
 * <p>真实 PG + 真实 {@link AiSkillDefinitionService}，只 mock {@link LlmClient}。
 */
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/sql/test-skill-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Sql(scripts = "/sql/cleanup-test-data.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
@DisplayName("SkillEngine Spring 集成（真实 DB）")
class SkillEngineIntegrationTest {

    @Autowired SkillEngine engine;
    @Autowired SkillRegistry registry;
    @Autowired AiSkillDefinitionService service;
    @Autowired com.zzdzz.ai.llm.router.ModelRouter router;

    @MockitoBean LlmClient llmClient;

    @Test
    @DisplayName("Bean 装配：所有核心 Bean + 真实 ModelRouter 索引")
    void shouldWireAllBeans() {
        assertThat(engine).isNotNull();
        assertThat(registry).isNotNull();
        assertThat(router).isNotNull();
        // @Sql AFTER_TEST_METHOD 已注入 test-model，强制 rebuild 让内存索引同步
        router.rebuild();
        assertThat(router.findEnabled()).extracting("code").contains("test-model");
    }

    @Test
    @DisplayName("真实 DB → Registry 缓存加载")
    void shouldLoadSkillsFromRealDb() {
        registry.reloadAll();

        // 真实数据：3 种子 + 6 test 数据 = 至少 9 条
        assertThat(registry.size()).isGreaterThanOrEqualTo(9);
        assertThat(registry.listCodes()).contains("test.e2e", "test.reload", "test.full");
    }

    @Test
    @DisplayName("Engine 全链路：Registry(真实DB) + ContextBuilder + LLM Mock")
    void shouldCompleteFullInvocation() {
        registry.reloadAll();

        when(llmClient.chat(any(), any())).thenReturn(
                LlmChatResult.builder()
                        .model("test-model")
                        .content("Hello from real DB + mocked LLM")
                        .promptTokens(10)
                        .completionTokens(5)
                        .build());

        SkillRequest req = SkillRequest.builder()
                .skillCode("test.full")
                .userInput("say hi")
                .vars(Map.of("topic", "greeting"))
                .build();

        SkillResponse resp = engine.invoke(req);

        assertThat(resp.isSuccess()).isTrue();
        assertThat(resp.getContent()).isEqualTo("Hello from real DB + mocked LLM");
        assertThat(resp.getSkillCode()).isEqualTo("test.full");
        verify(llmClient, times(1)).chat(any(), any());
    }

    @Test
    @DisplayName("Skill 不存在 → success=false + 不调 LLM")
    void shouldNotCallLlmWhenSkillMissing() {
        registry.reloadAll();

        SkillRequest req = SkillRequest.builder()
                .skillCode("ghost.skill")
                .userInput("hi")
                .vars(Map.of())
                .build();

        SkillResponse resp = engine.invoke(req);

        assertThat(resp.isSuccess()).isFalse();
        assertThat(resp.getErrorCode()).isEqualTo(4113);  // AI_CONFIG_SKILL_NOT_FOUND
        verify(llmClient, never()).chat(any(), any());
    }

    @Test
    @DisplayName("AiConstants.SKILL_GLOBAL_TIMEOUT_MILLIS = 60s")
    void shouldHave60sGlobalTimeout() {
        assertThat(AiConstants.SKILL_GLOBAL_TIMEOUT_MILLIS).isEqualTo(600_000L);
    }
}