package com.zzdzz.business.novel.service.generation;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 启动期把 Spring 注入的 Primary ObjectMapper（来自 JacksonConfig 的
 * Long→String 序列化规则）绑定到 {@link SseStreamSupport} 的静态 MAPPER。
 *
 * <p>用构造注入而非 {@code @PostConstruct} 是为了保证绑定时机在所有依赖
 * SseStreamSupport 的业务 Bean 初始化之前完成，避免
 * {@code StreamedGenerationService} 在 Configurer 还没跑时先抢着发送
 * SSE 事件导致 entityId 还是数字。
 *
 * @author zzdzz
 * @since 2026-08-16
 */
@Slf4j
@Component
public class SseStreamSupportConfigurer {

    public SseStreamSupportConfigurer(ObjectMapper objectMapper) {
        SseStreamSupport.bindObjectMapper(objectMapper);
        log.info("[SSE] SseStreamSupportConfigurer 初始化完成，SSE 链路 ObjectMapper 已切到 Spring Primary Bean");
    }
}
