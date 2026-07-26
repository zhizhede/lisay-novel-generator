package com.zzdzz.ai.integration;

import com.zzdzz.ai.llm.client.LlmClient;
import com.zzdzz.ai.llm.model.LlmChatRequest;
import com.zzdzz.ai.llm.model.LlmChatResult;
import com.zzdzz.ai.llm.model.Message;
import com.zzdzz.ai.persistence.entity.AuditLogDO;
import com.zzdzz.ai.service.AuditLogService;
import com.zzdzz.ai.skill.engine.SkillEngine;
import com.zzdzz.ai.skill.model.SkillRequest;
import com.zzdzz.ai.skill.model.SkillResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * AuditLog 端到端集成测试（真 DB，mock LLM 避免烧钱）。
 *
 * <p>验证：engine.invoke() 完成后，ai_audit_log 表自动写入一行真实数据，
 * 包含 token 估算 + 真实 token + traceId 等。
 */
@DisplayName("AuditLog 真 DB 集成测试")
@SpringBootTest
@ActiveProfiles("test")
@org.springframework.test.context.jdbc.Sql(scripts = {
        "/sql/create-audit-table.sql",
        "/sql/setup-full-skills.sql"
}, executionPhase = org.springframework.test.context.jdbc.Sql.ExecutionPhase.BEFORE_TEST_METHOD)
class AuditLogIntegrationTest {

    @Autowired SkillEngine engine;
    @Autowired AuditLogService auditService;
    @MockitoBean LlmClient llmClient;

    private SkillRequest sampleReq(String skillCode) {
        return SkillRequest.builder()
                .skillCode(skillCode)
                .userInput("hi")
                .vars(Map.of("topic", "test"))
                .userId(99L)
                .userType("CLIENT")
                .traceId("trace-itest-" + System.nanoTime())
                .build();
    }

    private LlmChatResult mockedLlmResult() {
        return LlmChatResult.builder()
                .model("gpt-4o-mini")
                .content("response-content")
                .promptTokens(20)
                .completionTokens(15)
                .finishReason("stop")
                .build();
    }

    @Test
    @DisplayName("successful invoke → ai_audit_log 自动写入 success=true")
    void shouldPersistAuditOnSuccess() {
        when(llmClient.chat(any(LlmChatRequest.class), any())).thenReturn(mockedLlmResult());

        SkillResponse resp = engine.invoke(sampleReq("novel.outline"));
        assertThat(resp.isSuccess()).isTrue();

        List<AuditLogDO> logs = auditService.findByTraceId(resp.getTraceId());
        assertThat(logs).as("应找到与 traceId 关联的审计行").isNotEmpty();

        AuditLogDO a = logs.get(0);
        assertThat(a.getSuccess()).isTrue();
        assertThat(a.getSkillCode()).isEqualTo("novel.outline");
        assertThat(a.getUserId()).isEqualTo(99L);
        assertThat(a.getUserType()).isEqualTo("CLIENT");
        assertThat(a.getTotalTokens()).isEqualTo(35); // 20 + 15
        assertThat(a.getModelUsed()).isEqualTo("gpt-4o-mini");
        assertThat(a.getLatencyMs()).isGreaterThanOrEqualTo(0);
        assertThat(a.getInvokedAt()).isNotNull();
    }

    @Test
    @DisplayName("failed invoke → ai_audit_log 仍写入 success=false + errorCode")
    void shouldPersistAuditOnFailure() {
        String traceId = "trace-fail-" + System.nanoTime();
        SkillRequest req = SkillRequest.builder()
                .skillCode("ghost.skill.does.not.exist")
                .userInput("hi")
                .userId(100L)
                .traceId(traceId)
                .build();

        SkillResponse resp = engine.invoke(req);
        assertThat(resp.isSuccess()).isFalse();

        List<AuditLogDO> logs = auditService.findByTraceId(traceId);
        assertThat(logs).as("失败调用也写审计").hasSize(1);
        AuditLogDO a = logs.get(0);
        assertThat(a.getSuccess()).isFalse();
        assertThat(a.getErrorCode()).isEqualTo(resp.getErrorCode());
        assertThat(a.getErrorMessage()).isNotBlank();
        assertThat(a.getTotalTokens()).isEqualTo(0); // 失败无 token
    }

    @Test
    @DisplayName("findRecentBySkill 返回真实 DB 数据（按 skill_code 过滤 + 倒序）")
    void shouldQueryRecentBySkill() {
        when(llmClient.chat(any(), any())).thenReturn(mockedLlmResult());
        engine.invoke(sampleReq("novel.chapter"));

        List<AuditLogDO> logs = auditService.findRecentBySkill("novel.chapter", 5);
        assertThat(logs).isNotEmpty();
        for (AuditLogDO a : logs) {
            assertThat(a.getSkillCode()).isEqualTo("novel.chapter");
            assertThat(a.getInvokedAt()).isNotNull();
        }
        // 倒序：最新在前
        if (logs.size() >= 2) {
            assertThat(logs.get(0).getInvokedAt())
                    .isAfterOrEqualTo(logs.get(logs.size() - 1).getInvokedAt());
        }
    }
}
