package com.zzdzz.ai.service;

import com.zzdzz.ai.persistence.entity.AuditLogDO;
import com.zzdzz.ai.persistence.mapper.AuditLogMapper;
import com.zzdzz.ai.service.converter.AuditLogConverter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AuditLogService 单元测试（Mapper mock）。
 *
 * <p>路径说明：与 {@link AuditLogService} 同包（{@code com.zzdzz.ai.service}）。
 *
 * <p>覆盖：
 * <ul>
 *   <li>{@code saveQuietly}：成功 + invokedAt 缺省值</li>
 *   <li>{@code saveQuietly}：Mapper 抛异常 → 不抛出（返回 false）</li>
 *   <li>{@code findByTraceId} / {@code findRecentBySkill} / {@code sumTokensByUser}：参数空值安全</li>
 * </ul>
 */
@DisplayName("AuditLogService 审计日志服务")
class AuditLogServiceTest {

    private AuditLogMapper mapper;
    private AuditLogService service;

    @BeforeEach
    void setUp() {
        mapper = mock(AuditLogMapper.class);
        AuditLogConverter converter = new AuditLogConverter();
        service = new AuditLogService(mapper, converter);
    }

    private AuditLogDO newLog() {
        AuditLogDO a = new AuditLogDO();
        a.setTraceId("trace-1");
        a.setSkillCode("novel.outline");
        a.setUserId(42L);
        a.setUserType("CLIENT");
        a.setPromptChars(10);
        a.setResponseChars(20);
        a.setTotalTokens(100);
        a.setModelUsed("gpt-4o-mini");
        a.setLatencyMs(1234);
        a.setSuccess(true);
        a.setErrorCode(0);
        a.setInvokedAt(OffsetDateTime.now());
        return a;
    }

    @Test
    @DisplayName("saveQuietly：写入成功 → 返回 true")
    void shouldSaveQuietly() {
        when(mapper.insertAudit(any(AuditLogDO.class))).thenReturn(1);
        boolean ok = service.saveQuietly(newLog());
        assertThat(ok).isTrue();

        ArgumentCaptor<AuditLogDO> cap = ArgumentCaptor.forClass(AuditLogDO.class);
        verify(mapper).insertAudit(cap.capture());
        assertThat(cap.getValue().getTraceId()).isEqualTo("trace-1");
    }

    @Test
    @DisplayName("saveQuietly：invokedAt 为空 → 自动填 now()")
    void shouldAutoFillInvokedAt() {
        AuditLogDO a = newLog();
        a.setInvokedAt(null);
        when(mapper.insertAudit(any(AuditLogDO.class))).thenReturn(1);

        service.saveQuietly(a);

        ArgumentCaptor<AuditLogDO> cap = ArgumentCaptor.forClass(AuditLogDO.class);
        verify(mapper).insertAudit(cap.capture());
        assertThat(cap.getValue().getInvokedAt()).isNotNull();
    }

    @Test
    @DisplayName("saveQuietly：Mapper 抛异常 → 吞掉 + 返回 false")
    void shouldSwallowMapperException() {
        when(mapper.insertAudit(any(AuditLogDO.class)))
                .thenThrow(new RuntimeException("DB down"));
        boolean ok = service.saveQuietly(newLog());
        assertThat(ok).isFalse();
    }

    @Test
    @DisplayName("saveQuietly：null → 返回 false 不调用 Mapper")
    void shouldIgnoreNull() {
        boolean ok = service.saveQuietly(null);
        assertThat(ok).isFalse();
        verify(mapper, org.mockito.Mockito.never()).insertAudit(any());
    }

    @Test
    @DisplayName("findByTraceId：空字符串 → 返回空 list")
    void shouldHandleEmptyTraceId() {
        assertThat(service.findByTraceId(null)).isEmpty();
        assertThat(service.findByTraceId("")).isEmpty();
    }

    @Test
    @DisplayName("findRecentBySkill：limit 越界 → 钳制到 [1, 100]")
    void shouldClampLimit() {
        when(mapper.selectRecentBySkill(any(), org.mockito.ArgumentMatchers.eq(100)))
                .thenReturn(List.of(newLog()));
        assertThat(service.findRecentBySkill("novel.outline", 999)).hasSize(1);
    }

    @Test
    @DisplayName("sumTokensByUser：null userId / 时间 → 返回 0")
    void shouldHandleNullInSum() {
        assertThat(service.sumTokensByUser(null, OffsetDateTime.now(), OffsetDateTime.now()))
                .isEqualTo(0L);
    }
}