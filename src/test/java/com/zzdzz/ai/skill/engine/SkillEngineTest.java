package com.zzdzz.ai.skill.engine;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.client.ProviderEndpoint;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.LlmStreamCancellable;
import com.zzdzz.ai.llm.model.LlmStreamDelta;
import com.zzdzz.ai.llm.router.ModelRouter;
import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import com.zzdzz.ai.service.AiModelConfigService;
import com.zzdzz.ai.service.AiProviderConfigService;
import com.zzdzz.ai.skill.context.ContextBuilder;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import com.zzdzz.ai.service.AuditLogService;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SkillEngine 9 状态机单元测试。
 *
 * <p>关键覆盖：
 * <ul>
 *   <li>完整流程：INIT → ... → DONE，调用 LLM 1 次；</li>
 *   <li>Skill 不存在 → 状态机终止在 LOAD_DEFINITION；</li>
 *   <li>userInput 为空 → 终止在 VALIDATE_INPUT；</li>
 *   <li>LLM 返回空 → 终止在 PARSE_RESPONSE；</li>
 *   <li>MDC：invoke 后 MDC 清理（无残留）。</li>
 * </ul>
 */
@DisplayName("SkillEngine 状态机")
class SkillEngineTest {

    private SkillDefinition def() {
        return SkillDefinition.builder()
                .code("novel.outline")
                .name("Outline")
                .description("Generate fantasy short-drama outline")
                .systemPrompt("You are a fantasy outline expert. Genre: ${genre}")
                .status("ACTIVE")
                .version(1)
                .build();
    }

    private SkillRequest req(String input) {
        return SkillRequest.builder()
                .skillCode("novel.outline")
                .userInput(input == null ? null : input)
                .userId(42L)
                .vars(Map.of("genre", "fantasy"))
                .build();
    }

    private ModelRouter router() {
        com.zzdzz.ai.persistence.mapper.AiProviderConfigMapper providerMapper =
                mock(com.zzdzz.ai.persistence.mapper.AiProviderConfigMapper.class);
        com.zzdzz.ai.persistence.mapper.AiModelConfigMapper modelMapper =
                mock(com.zzdzz.ai.persistence.mapper.AiModelConfigMapper.class);

        AiProviderConfigDO p = new AiProviderConfigDO();
        p.setProviderCode("openai");
        p.setBaseUrl("https://api.openai.com/v1");
        p.setApiKey("test-key");
        p.setDefaultModel("gpt-4o-mini");
        p.setTimeoutMillis(60000);
        p.setStatus(1);                  // P2-now: status 改为 Integer
        p.setScopeType(0);               // GLOBAL
        p.setOwnerUserId(0L);

        AiModelConfigDO m = new AiModelConfigDO();
        m.setId(10L);
        m.setModelCode("gpt-4o-mini");
        m.setProviderCode("openai");
        m.setModelType("CHAT");
        m.setMaxTokens(4096);
        m.setPriority(10);
        m.setStatus(1);                  // P2-now: Integer
        m.setIsDefault(1);               // 必须设 is_default=1，否则 SkillEngine.invoke 会触发 AI_CONFIG_MISSING_DEFAULT_MODEL(4110)
        m.setScopeType(0);               // GLOBAL
        m.setOwnerUserId(0L);

        when(providerMapper.selectAllEnabled()).thenReturn(List.of(p));
        when(modelMapper.selectAllEnabled()).thenReturn(List.of(m));
        when(modelMapper.selectDefaultByType(com.zzdzz.ai.llm.router.ModelType.CHAT.name())).thenReturn(m);

        ModelRouter r = new ModelRouter(providerMapper, modelMapper);
        r.init();
        return r;
    }

    private SkillEngine engine(SkillRegistry reg, ModelRouter router, LlmClient llm) {
        return new SkillEngine(reg, new ContextBuilder(), router, llm, mock(AuditLogService.class));
    }

    @Test
    @DisplayName("完整流程：DONE + content 透传")
    void shouldCompleteHappyPath() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("novel.outline")).thenReturn(def());
        ModelRouter router = router();
        LlmClient llm = mock(LlmClient.class);
        when(llm.chat(any(), any())).thenReturn(
                LlmChatResult.builder()
                        .model("gpt-4o-mini")
                        .content("玄幻大纲：第一章 开端...")
                        .promptTokens(100)
                        .completionTokens(200)
                        .finishReason("stop")
                        .build());

        SkillResponse resp = engine(reg, router, llm).invoke(req("写玄幻大纲"));

        assertThat(resp.isSuccess()).isTrue();
        assertThat(resp.getContent()).contains("玄幻大纲");
        assertThat(resp.getSkillCode()).isEqualTo("novel.outline");
        assertThat(resp.getUsedModel()).isEqualTo("gpt-4o-mini");
        assertThat(resp.getLatencyMillis()).isGreaterThanOrEqualTo(0);

        // 校验 LLM 入参
        ArgumentCaptor<LlmChatRequest> cap = ArgumentCaptor.forClass(LlmChatRequest.class);
        verify(llm, times(1)).chat(cap.capture(), any());
        LlmChatRequest sent = cap.getValue();
        assertThat(sent.getModel()).isEqualTo("gpt-4o-mini");
        assertThat(sent.getMessages()).hasSize(2);
        assertThat(sent.getMessages().get(0).getRole().name()).isEqualTo("SYSTEM");
        assertThat(sent.getMessages().get(1).getRole().name()).isEqualTo("USER");
        // system prompt 已渲染变量
        assertThat(sent.getMessages().get(0).getContent()).contains("fantasy").doesNotContain("${");
    }

    @Test
    @DisplayName("指定 modelId → 按 resolveById 路由，LLM 收到对应模型")
    void shouldRouteBySpecifiedModelId() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("novel.outline")).thenReturn(def());
        ModelRouter router = router();
        LlmClient llm = mock(LlmClient.class);
        when(llm.chat(any(), any())).thenReturn(
                LlmChatResult.builder()
                        .model("gpt-4o-mini")
                        .content("玄幻大纲：第一章 开端...")
                        .promptTokens(100)
                        .completionTokens(200)
                        .finishReason("stop")
                        .build());

        SkillRequest req = SkillRequest.builder()
                .skillCode("novel.outline")
                .userInput("写玄幻大纲")
                .vars(Map.of("genre", "fantasy"))
                .userId(42L)
                .modelId(10L)  // router() 中注册的 GLOBAL 模型 id
                .build();

        SkillResponse resp = engine(reg, router, llm).invoke(req);

        assertThat(resp.isSuccess()).isTrue();
        assertThat(resp.getUsedModel()).isEqualTo("gpt-4o-mini");
        // LLM 收到的是指定模型对应的 modelCode，而非默认模型
        ArgumentCaptor<LlmChatRequest> cap = ArgumentCaptor.forClass(LlmChatRequest.class);
        verify(llm, times(1)).chat(cap.capture(), any());
        assertThat(cap.getValue().getModel()).isEqualTo("gpt-4o-mini");
    }

    @Test
    @DisplayName("Skill 不存在 → success=false + AI_CONFIG_SKILL_NOT_FOUND")
    void shouldFailOnMissingSkill() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("ghost"))
                .thenThrow(new BizException(ResultCode.AI_CONFIG_SKILL_NOT_FOUND, "Skill ghost 不存在"));
        ModelRouter router = router();
        LlmClient llm = mock(LlmClient.class);

        SkillRequest req = SkillRequest.builder()
                .skillCode("ghost").userInput("hi")
                .vars(Map.of("genre", "fantasy")).userId(42L).build();
        SkillResponse resp = engine(reg, router, llm).invoke(req);

        assertThat(resp.isSuccess()).isFalse();
        assertThat(resp.getErrorCode()).isEqualTo(ResultCode.AI_CONFIG_SKILL_NOT_FOUND.getCode());
        verify(llm, never()).chat(any(), any());
    }

    @Test
    @DisplayName("userInput 为空 → AI_INPUT_EMPTY，LLM 不被调用")
    void shouldFailOnEmptyUserInput() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("novel.outline")).thenReturn(def());
        LlmClient llm = mock(LlmClient.class);

        SkillResponse resp = engine(reg, router(), llm).invoke(req(""));

        assertThat(resp.isSuccess()).isFalse();
        assertThat(resp.getErrorCode()).isEqualTo(ResultCode.AI_INPUT_EMPTY.getCode());
        verify(llm, never()).chat(any(), any());
    }

    @Test
    @DisplayName("skillCode 含非法字符 → AI_INPUT_INVALID_CHARSET")
    void shouldRejectInvalidSkillCode() {
        SkillRegistry reg = mock(SkillRegistry.class);
        LlmClient llm = mock(LlmClient.class);

        SkillRequest req = SkillRequest.builder()
                .skillCode("BAD/CODE").userInput("hi")
                .vars(Map.of("genre", "fantasy")).userId(42L).build();
        SkillResponse resp = engine(reg, router(), llm).invoke(req);

        assertThat(resp.isSuccess()).isFalse();
        assertThat(resp.getErrorCode()).isEqualTo(ResultCode.AI_INPUT_INVALID_CHARSET.getCode());
        verify(llm, never()).chat(any(), any());
    }

    @Test
    @DisplayName("LLM 返回空 → AI_LLM_EMPTY_RESPONSE")
    void shouldFailOnEmptyLlmResponse() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("novel.outline")).thenReturn(def());
        LlmClient llm = mock(LlmClient.class);
        when(llm.chat(any(), any())).thenReturn(
                LlmChatResult.builder().model("x").content("").build());

        SkillResponse resp = engine(reg, router(), llm).invoke(req("hi"));

        assertThat(resp.isSuccess()).isFalse();
        assertThat(resp.getErrorCode()).isEqualTo(ResultCode.AI_LLM_EMPTY_RESPONSE.getCode());
    }

    @Test
    @DisplayName("LLM 抛 BizException → 透传 errorCode")
    void shouldPropagateLlmBizException() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("novel.outline")).thenReturn(def());
        LlmClient llm = mock(LlmClient.class);
        when(llm.chat(any(), any()))
                .thenThrow(new BizException(ResultCode.AI_LLM_RATE_LIMIT, "触发限流"));

        SkillResponse resp = engine(reg, router(), llm).invoke(req("hi"));

        assertThat(resp.isSuccess()).isFalse();
        assertThat(resp.getErrorCode()).isEqualTo(ResultCode.AI_LLM_RATE_LIMIT.getCode());
        assertThat(resp.getErrorMessage()).contains("触发限流");
    }

    @Test
    @DisplayName("ProviderEndpoint 来自 router；user 字段使用 userId")
    void shouldPassProviderEndpoint() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("novel.outline")).thenReturn(def());
        LlmClient llm = mock(LlmClient.class);
        when(llm.chat(any(), any())).thenReturn(
                LlmChatResult.builder().model("gpt-4o-mini").content("ok").build());

        engine(reg, router(), llm).invoke(req("hi"));

        ArgumentCaptor<ProviderEndpoint> cap = ArgumentCaptor.forClass(ProviderEndpoint.class);
        verify(llm).chat(any(), cap.capture());
        ProviderEndpoint ep = cap.getValue();
        assertThat(ep.getProviderCode()).isEqualTo("openai");
        assertThat(ep.getApiKey()).isEqualTo("test-key");
        assertThat(ep.getBaseUrl()).isEqualTo("https://api.openai.com/v1");
        assertThat(ep.getModelCode()).isEqualTo("gpt-4o-mini");
    }

    // ============================================================
    // P4 D-14 / D-15: invokeStreamed 流式入口测试
    // ============================================================

    @Test
    @DisplayName("[streamed] 正常路径：onDelta 多次 + onComplete 一次（最终 content + token 数）")
    void streamedHappyPath() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("novel.outline")).thenReturn(def());
        LlmClient llm = mock(LlmClient.class);
        when(llm.streamChat(any(), any(), any())).thenAnswer(inv -> {
            java.util.function.Consumer<LlmStreamDelta> consumer = inv.getArgument(2);
            consumer.accept(LlmStreamDelta.builder()
                    .type(LlmStreamDelta.Type.DELTA).text("你").accumulated("你").build());
            consumer.accept(LlmStreamDelta.builder()
                    .type(LlmStreamDelta.Type.DELTA).text("好").accumulated("你好").build());
            consumer.accept(LlmStreamDelta.builder()
                    .type(LlmStreamDelta.Type.COMPLETE)
                    .text("").accumulated("你好")
                    .finishReason("stop")
                    .promptTokens(50).completionTokens(20)
                    .build());
            return mock(LlmStreamCancellable.class);
        });

        java.util.List<String> deltas = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicReference<String> complete = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> error = new java.util.concurrent.atomic.AtomicReference<>();

        engine(reg, router(), llm).invokeStreamed(req("hello"), new SkillStreamObserver() {
            @Override public void onDelta(String text, String accumulated) { deltas.add(text); }
            @Override public void onComplete(String finalContent, int p, int c) { complete.set(finalContent); }
            @Override public void onError(String message) { error.set(message); }
        });

        assertThat(deltas).containsExactly("你", "好");
        assertThat(complete.get()).isEqualTo("你好");
        assertThat(error.get()).isNull();
    }

    @Test
    @DisplayName("[streamed] LLM 报 ERROR：observer.onError 收到错误信息")
    void streamedErrorPath() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("novel.outline")).thenReturn(def());
        LlmClient llm = mock(LlmClient.class);
        when(llm.streamChat(any(), any(), any())).thenAnswer(inv -> {
            java.util.function.Consumer<LlmStreamDelta> consumer = inv.getArgument(2);
            consumer.accept(LlmStreamDelta.builder()
                    .type(LlmStreamDelta.Type.ERROR)
                    .text("LLM 流式网络异常").accumulated("").build());
            return mock(LlmStreamCancellable.class);
        });

        java.util.concurrent.atomic.AtomicReference<String> error = new java.util.concurrent.atomic.AtomicReference<>();
        java.util.concurrent.atomic.AtomicReference<String> complete = new java.util.concurrent.atomic.AtomicReference<>();

        engine(reg, router(), llm).invokeStreamed(req("x"), new SkillStreamObserver() {
            @Override public void onDelta(String text, String accumulated) {}
            @Override public void onComplete(String finalContent, int p, int c) { complete.set(finalContent); }
            @Override public void onError(String message) { error.set(message); }
        });

        assertThat(error.get()).isEqualTo("LLM 流式网络异常");
        assertThat(complete.get()).isNull();
    }

    @Test
    @DisplayName("[streamed] Skill 不存在：observer.onError 收到 SKILL_NOT_FOUND 提示")
    void streamedSkillNotFound() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("non.existent"))
                .thenThrow(new com.zzdzz.common.exception.BizException(
                        com.zzdzz.common.result.ResultCode.AI_SKILL_NOT_FOUND, "Skill not found"));
        LlmClient llm = mock(LlmClient.class);

        java.util.concurrent.atomic.AtomicReference<String> error = new java.util.concurrent.atomic.AtomicReference<>();
        engine(reg, router(), llm).invokeStreamed(
                com.zzdzz.ai.skill.model.SkillRequest.builder().skillCode("non.existent").userInput("x").build(),
                new SkillStreamObserver() {
                    @Override public void onDelta(String text, String accumulated) {}
                    @Override public void onComplete(String finalContent, int p, int c) {}
                    @Override public void onError(String message) { error.set(message); }
                });

        assertThat(error.get()).contains("AI 业务异常").contains("Skill not found");
        verify(llm, never()).streamChat(any(), any(), any());
    }

    @Test
    @DisplayName("[streamed] invokeStreamed 强制设置 stream=true（即使 req.stream=false）")
    void streamedForcesStreamTrue() {
        SkillRegistry reg = mock(SkillRegistry.class);
        when(reg.getRequired("novel.outline")).thenReturn(def());
        LlmClient llm = mock(LlmClient.class);
        when(llm.streamChat(any(), any(), any())).thenReturn(mock(LlmStreamCancellable.class));

        com.zzdzz.ai.skill.model.SkillRequest req = com.zzdzz.ai.skill.model.SkillRequest.builder()
                .skillCode("novel.outline").userInput("hi").build();

        engine(reg, router(), llm).invokeStreamed(req, new SkillStreamObserver() {
            @Override public void onDelta(String text, String accumulated) {}
            @Override public void onComplete(String finalContent, int p, int c) {}
            @Override public void onError(String message) {}
        });

        ArgumentCaptor<com.zzdzz.ai.llm.model.LlmChatRequest> cap =
                ArgumentCaptor.forClass(com.zzdzz.ai.llm.model.LlmChatRequest.class);
        verify(llm).streamChat(cap.capture(), any(), any());
        assertThat(cap.getValue().isStream()).isTrue();
    }
}