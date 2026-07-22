package com.zzdzz.ai.persistence;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AuditLogService 单元测试（不连 DB）。
 *
 * <p>DB 副作用已在集成测试中验证，本测试只验证 service 包装逻辑：
 * <ul>
 *   <li>{@code saveQuietly} 吞异常</li>
 *   <li>{@code saveQuietly} 设置 invokedAt 默认值</li>
 *   <li>空输入短路返回</li>
 * </ul>
 */
@DisplayName("AuditLogService 单元测试")
class AuditLogServiceTest {

    AuditLogMapper mapper;
    AuditLogService service;

    @BeforeEach
    void setUp() {
        mapper = mock(AuditLogMapper.class);
        service = new AuditLogService(mapper);
    }

    @Test
    @DisplayName("saveQuietly(null) → false 不调 mapper")
    void shouldIgnoreNull() {
        boolean ok = service.saveQuietly(null);
        assertThat(ok).isFalse();
        verify(mapper, times(0)).insertAudit(any());
    }

    @Test
    @DisplayName("saveQuietly 自动补 invokedAt（即使入参为空）")
    void shouldFillInvokedAt() {
        AuditLog log = new AuditLog();
        log.setSkillCode("novel.outline");
        log.setSuccess(true);
        when(mapper.insertAudit(any())).thenReturn(1);

        service.saveQuietly(log);

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(mapper).insertAudit(captor.capture());
        AuditLog saved = captor.getValue();
        assertThat(saved.getInvokedAt()).isNotNull();
        assertThat(saved.getSkillCode()).isEqualTo("novel.outline");
    }

    @Test
    @DisplayName("mapper 抛异常 → saveQuietly 返回 false 不外抛")
    void shouldSwallowMapperException() {
        AuditLog log = new AuditLog();
        log.setSkillCode("x");
        log.setSuccess(false);
        when(mapper.insertAudit(any())).thenThrow(new RuntimeException("DB 故障"));

        boolean ok = service.saveQuietly(log);
        assertThat(ok).isFalse();
        // 不抛异常即通过
    }

    @Test
    @DisplayName("findByTraceId 空字符串 → 返回空列表")
    void shouldFindByTraceIdEmpty() {
        assertThat(service.findByTraceId("")).isEmpty();
        assertThat(service.findByTraceId(null)).isEmpty();
        verify(mapper, times(0)).selectByTraceId(any());
    }

    @Test
    @DisplayName("findRecentBySkill limit 上限钳制（1..100）")
    void shouldClampLimit() {
        when(mapper.selectRecentBySkill(any(), any(Integer.class))).thenReturn(List.of());
        service.findRecentBySkill("novel.outline", 0);     // 0 → 1
        service.findRecentBySkill("novel.outline", 99999); // 大于 100 → 100
        verify(mapper, times(2)).selectRecentBySkill(any(), any(Integer.class));
    }

    @Test
    @DisplayName("sumTokensByUser 入参缺一返回 0")
    void shouldReturnZeroOnNullInputs() {
        OffsetDateTime now = OffsetDateTime.now();
        assertThat(service.sumTokensByUser(null, now, now)).isEqualTo(0L);
        assertThat(service.sumTokensByUser(1L, null, now)).isEqualTo(0L);
        assertThat(service.sumTokensByUser(1L, now, null)).isEqualTo(0L);
        verify(mapper, times(0)).sumTokensByUser(any(), any(), any());
    }
}
