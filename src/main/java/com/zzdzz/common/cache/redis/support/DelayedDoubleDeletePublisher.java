package com.zzdzz.common.cache.redis.support;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * 延迟双删任务发布器（P3 V2 基建，2026-07-30）。
 *
 * <p>业务侧通过 {@code @RedisCacheEvict(delay = true)} 或直接调 {@link #scheduleEvict} 发布任务到 Redis ZSET，
 * 由 {@link com.zzdzz.common.cache.redis.scheduler.DelayedDoubleDeleteScheduler} 定时扫描执行。
 *
 * <p><b>ZSET 设计</b>：
 * <ul>
 *   <li>key: {@code <zsetKey>}（默认 {@code cache:delay:evict}，YAML 可配）</li>
 *   <li>score: 执行时间戳（{@code System.currentTimeMillis() + delayMs}）</li>
 *   <li>member: 待删的 cache key（业务侧拼好的完整 key，纯字符串）</li>
 * </ul>
 *
 * <p><b>序列化器</b>：用 {@link StringRedisTemplate}（非 JSON），避免被业务 JSON 序列化器误解析。
 *
 * @author novel-generator
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DelayedDoubleDeletePublisher {

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisCacheProperties properties;

    /**
     * 投递一条延迟双删任务。
     *
     * @param cacheKey 完整的 cache key（如 {@code "chat:recent:1:2082507184044445698"}）
     * @param delayMs  延迟时长（ms），≤0 用 {@link RedisCacheProperties#getDefaultDelayMs()}
     */
    public void scheduleEvict(String cacheKey, long delayMs) {
        if (cacheKey == null || cacheKey.isEmpty()) return;
        long actualDelay = delayMs <= 0 ? properties.getDefaultDelayMs() : delayMs;
        long executeAt = System.currentTimeMillis() + actualDelay;
        String zsetKey = properties.getZsetKey();
        try {
            Boolean added = stringRedisTemplate.opsForZSet().add(zsetKey, cacheKey, executeAt);
            // 给 ZSET 也加 TTL（最坏情况 delayMs * 10，防止无限累积）
            stringRedisTemplate.expire(zsetKey, Duration.ofMillis(actualDelay * 10L + 60_000L));
            log.debug("[RedisCacheEvict] schedule key={} delayMs={} executeAt={} added={}",
                    cacheKey, actualDelay, executeAt, added);
        } catch (Exception e) {
            // 发布失败不影响主业务 —— 靠 TTL 自然过期兜底
            log.warn("[RedisCacheEvict] publish failed (will rely on TTL to expire): {}", e.getMessage());
        }
    }
}