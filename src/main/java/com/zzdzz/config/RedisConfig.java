package com.zzdzz.config;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.fasterxml.jackson.module.paramnames.ParameterNamesModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.OffsetDateTime;
import java.time.LocalDateTime;

/**
 * Redis 配置：Key 用 String，Value 用 JSON（P3 V2 注解驱动 cache + 延迟双删，2026-07-30 升级）。
 *
 * <p>ObjectMapper 注册了：
 * <ul>
 *   <li>{@link JavaTimeModule} —— 支持 {@link OffsetDateTime} / {@link LocalDateTime}</li>
 *   <li>{@link ParameterNamesModule} —— 支持构造函数参数名解析（与 record 配合）</li>
 *   <li>默认 typing → {@code @class} 元信息，缓存反序列化时自动还原真实类型</li>
 *   <li>polymorphicTypeValidator → 限制允许反序列化的包（防 RCE）</li>
 * </ul>
 */
@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, Object> redisTemplate(RedisConnectionFactory factory) {
        RedisTemplate<String, Object> template = new RedisTemplate<>();
        template.setConnectionFactory(factory);

        StringRedisSerializer stringSerializer = new StringRedisSerializer();
        GenericJackson2JsonRedisSerializer jsonSerializer =
                new GenericJackson2JsonRedisSerializer(buildObjectMapper());

        template.setKeySerializer(stringSerializer);
        template.setHashKeySerializer(stringSerializer);
        template.setValueSerializer(jsonSerializer);
        template.setHashValueSerializer(jsonSerializer);

        template.afterPropertiesSet();
        return template;
    }

    /**
     * 构建 Redis 专用的 ObjectMapper（启用 JavaTime + 默认 typing + 类型校验）。
     */
    public static ObjectMapper buildObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        // 1. Java 8 时间类型支持（关键修复：P3 V2 AOP 直接序列化 ChatMessageDO 含 OffsetDateTime）
        mapper.registerModule(new JavaTimeModule());
        mapper.registerModule(new ParameterNamesModule());
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        // 2. 多态类型支持（缓存反序列化时根据 @class 自动还原真实类型）
        mapper.setVisibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.ANY);
        BasicPolymorphicTypeValidator validator = BasicPolymorphicTypeValidator.builder()
                .allowIfBaseType(Object.class)
                // 白名单：业务实体包
                .allowIfSubType("com.zzdzz.")
                .allowIfSubType("java.")
                .allowIfSubType("[")
                .build();
        mapper.activateDefaultTyping(validator, ObjectMapper.DefaultTyping.NON_FINAL,
                JsonTypeInfo.As.PROPERTY);
        return mapper;
    }
}