package com.zzdzz.ai.service.converter;

import com.zzdzz.ai.api.vo.AuditLogVO;
import com.zzdzz.ai.persistence.entity.AuditLogDO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AuditLogConverter 集成测试。
 *
 * <p>AuditLogDO 不继承 BaseAuditEntity（append-only），无 audit 元数据字段，
 * 所有 17 字段应 1:1 复制到 AuditLogVO。
 */
@DisplayName("AuditLogConverter 集成测试")
class AuditLogConverterTest {

    @Test
    @DisplayName("应正确复制所有 17 字段（AuditLogDO 无 audit 字段）")
    void shouldCopyAllFieldsWithoutIgnore() {
        AuditLogConverter converter = new AuditLogConverter();
        OffsetDateTime now = OffsetDateTime.now();

        // AuditLogDO 用 @Getter @Setter（无 builder），通过 setter + 无参构造器创建
        AuditLogDO source = new AuditLogDO();
        source.setId(1L);
        source.setTraceId("trace-abc-123");
        source.setSkillCode("SKILL-NOVEL-GENERATE");
        source.setUserId(42L);
        source.setUserType("client");
        source.setSessionId("session-xyz");
        source.setPromptChars(1500);
        source.setResponseChars(8000);
        source.setPromptTokensEst(500);
        source.setCompletionTokens(2500);
        source.setTotalTokens(3000);
        source.setModelUsed("gpt-4");
        source.setLatencyMs(15000);
        source.setSuccess(true);
        source.setErrorCode(null);
        source.setErrorMessage(null);
        source.setInvokedAt(now);

        AuditLogVO target = converter.toVO(source);

        assertThat(target).isNotNull();
        assertThat(target.getId()).isEqualTo(1L);
        assertThat(target.getTraceId()).isEqualTo("trace-abc-123");
        assertThat(target.getSkillCode()).isEqualTo("SKILL-NOVEL-GENERATE");
        assertThat(target.getUserId()).isEqualTo(42L);
        assertThat(target.getUserType()).isEqualTo("client");
        assertThat(target.getSessionId()).isEqualTo("session-xyz");
        assertThat(target.getPromptChars()).isEqualTo(1500);
        assertThat(target.getResponseChars()).isEqualTo(8000);
        assertThat(target.getPromptTokensEst()).isEqualTo(500);
        assertThat(target.getCompletionTokens()).isEqualTo(2500);
        assertThat(target.getTotalTokens()).isEqualTo(3000);
        assertThat(target.getModelUsed()).isEqualTo("gpt-4");
        assertThat(target.getLatencyMs()).isEqualTo(15000);
        assertThat(target.getSuccess()).isTrue();
        assertThat(target.getErrorCode()).isNull();
        assertThat(target.getErrorMessage()).isNull();
        assertThat(target.getInvokedAt()).isEqualTo(now);
    }

    @Test
    @DisplayName("失败调用应正确复制 errorCode 和 errorMessage")
    void shouldCopyErrorFieldsForFailure() {
        AuditLogConverter converter = new AuditLogConverter();

        AuditLogDO source = new AuditLogDO();
        source.setId(2L);
        source.setSkillCode("SKILL-FAIL-TEST");
        source.setSuccess(false);
        source.setErrorCode(4001);
        source.setErrorMessage("LLM 调用超时");

        AuditLogVO target = converter.toVO(source);

        assertThat(target).isNotNull();
        assertThat(target.getSuccess()).isFalse();
        assertThat(target.getErrorCode()).isEqualTo(4001);
        assertThat(target.getErrorMessage()).isEqualTo("LLM 调用超时");
    }
}