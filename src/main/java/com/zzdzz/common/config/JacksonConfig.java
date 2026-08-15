package com.zzdzz.common.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Jackson 全局序列化配置。
 *
 * <p>核心：<b>所有 Java {@code Long} / {@code long} 字段输出为 String</b>，
 * 避免前端 JS Number 精度丢失（19 位雪花 ID 超过 Number.MAX_SAFE_INTEGER=2^53-1）。
 *
 * <p>这是 Day 3 commit 49998f5 的扩展 —— 之前只修了前端接收侧，
 * 但 <b>后端 Jackson 序列化仍是数字</b>，JS 解析时精度丢失，
 * 后续回传又是错 ID，DB 查不到。
 *
 * <p>开启后影响整个项目的 Long 序列化（包括分页的 total / id 等）。
 * 前端所有 {@code .id} 必须用 {@code String(id)} 接收（见 ai.ts / chatSession.ts）。
 */
@Configuration
public class JacksonConfig {

    @Bean
    @Primary
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        // Java 8 time (OffsetDateTime, LocalDateTime 等)
        mapper.registerModule(new JavaTimeModule());
        mapper.disable(com.fasterxml.jackson.databind.SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        // [P4 回归修复 2026-08-16] 误传未在 DTO 定义的字段不要 fail-fast,
        // 保持向前兼容. 实际必填校验交给 @NotNull / @Valid 注解.
        // application.yml 的 spring.jackson.deserialization.fail-on-unknown-properties
        // 因为本 @Primary Bean 完全手动 new ObjectMapper() 不会读 yml, 必须显式配置.
        mapper.configure(
                com.fasterxml.jackson.databind.DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                false);

        // Long / long → String（避免前端 Number 精度丢失）
        SimpleModule longModule = new SimpleModule();
        longModule.addSerializer(Long.class, ToStringSerializer.instance);
        longModule.addSerializer(Long.TYPE, ToStringSerializer.instance);
        // BigInteger / BigDecimal 也用 String 输出（防止精度丢失）
        longModule.addSerializer(java.math.BigInteger.class, ToStringSerializer.instance);
        mapper.registerModule(longModule);
        return mapper;
    }
}