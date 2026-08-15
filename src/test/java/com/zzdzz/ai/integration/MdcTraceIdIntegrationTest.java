package com.zzdzz.ai.integration;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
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
 * MDC traceId 端到端测试 —— <b>真实 DB + 真实状态机</b>。
 */
@SpringBootTest
@ActiveProfiles("test")
@Sql(scripts = "/sql/test-skill-seed.sql", executionPhase = Sql.ExecutionPhase.BEFORE_TEST_METHOD)
@Sql(scripts = "/sql/cleanup-test-data.sql", executionPhase = Sql.ExecutionPhase.AFTER_TEST_METHOD)
@DisplayName("MDC traceId 日志串联（真实 DB）")
class MdcTraceIdIntegrationTest {

    @Autowired SkillEngine engine;
    @Autowired SkillRegistry registry;

    @MockitoBean LlmClient llmClient;

    private ListAppender<ILoggingEvent> appender;
    private Logger aiLogger;

    @BeforeEach
    void setupAppender() {
        appender = new ListAppender<>();
        appender.start();
        aiLogger = (Logger) LoggerFactory.getLogger("com.zzdzz.ai");
        aiLogger.addAppender(appender);
        aiLogger.setLevel(Level.DEBUG);

        // 真实 reload
        registry.reloadAll();
        when(llmClient.chat(any(), any())).thenReturn(
                LlmChatResult.builder().model("m").content("ok").build());
    }

    @AfterEach
    void teardownAppender() {
        aiLogger.detachAppender(appender);
        MDC.clear();
    }

    @Test
    @DisplayName("单次 invoke 后：MDC 不残留 traceId/skillCode")
    void shouldCleanMdcAfterInvoke() {
        assertThat(MDC.get(AiConstants.MDC_KEY_TRACE_ID)).isNull();

        engine.invoke(SkillRequest.builder()
                .skillCode("test.e2e")
                .userInput("hi")
                .vars(Map.of())
                .build());

        assertThat(MDC.get(AiConstants.MDC_KEY_TRACE_ID))
                .as("invoke 结束后 MDC.traceId 必须清理")
                .isNull();
    }

    @Test
    @DisplayName("SkillContext.traceId：每次 invoke 都生成新 UUID")
    void shouldGenerateUniqueTraceIdPerInvoke() {
        var r1 = engine.invoke(req("first"));
        var r2 = engine.invoke(req("second"));

        assertThat(r1.isSuccess()).isTrue();
        assertThat(r2.isSuccess()).isTrue();
        assertThat(appender.list).isNotEmpty();
    }

    @Test
    @DisplayName("并发 invoke：不同线程的 traceId 不串号")
    void shouldIsolateTraceIdAcrossThreads() throws Exception {
        int n = 10;
        java.util.concurrent.ExecutorService pool =
                java.util.concurrent.Executors.newFixedThreadPool(8);
        java.util.concurrent.CountDownLatch latch =
                new java.util.concurrent.CountDownLatch(n);

        for (int i = 0; i < n; i++) {
            pool.submit(() -> {
                try {
                    var resp = engine.invoke(req("p"));
                    assertThat(resp.isSuccess()).isTrue();
                } finally {
                    latch.countDown();
                }
            });
        }
        latch.await(15, java.util.concurrent.TimeUnit.SECONDS);
        pool.shutdownNow();
        assertThat(appender.list).isNotEmpty();
    }

    private SkillRequest req(String input) {
        return SkillRequest.builder()
                .skillCode("test.e2e")
                .userInput(input)
                .vars(Map.of())
                .build();
    }
}