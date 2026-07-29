package com.zzdzz.common.cache.redis.aspect;

import com.zzdzz.common.cache.redis.annotation.RedisCacheEvict;
import com.zzdzz.common.cache.redis.annotation.RedisCacheable;
import com.zzdzz.common.cache.redis.support.DelayedDoubleDeletePublisher;
import com.zzdzz.common.cache.redis.support.RedisCacheProperties;
import com.zzdzz.common.cache.redis.support.SpelKeyParser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.time.Duration;

/**
 * Redis 缓存 AOP 切面（P3 V2 基建，2026-07-30）。
 *
 * <p>拦截 {@link RedisCacheable} 与 {@link RedisCacheEvict}：
 * <ul>
 *   <li>{@link #aroundCacheable}：cache hit 直接返回；miss → proceed → 回填</li>
 *   <li>{@link #aroundEvict}：同步删 cache → proceed → 若 delay → 投递延迟双删任务</li>
 * </ul>
 *
 * <p><b>Key 拼接</b>：{@code <globalPrefix><cacheName><spelKey>}
 * （例：{@code "chat:recent:1:2082507184044445698"}）。
 *
 * <p><b>序列化</b>：使用 {@code RedisTemplate<String, Object>}（RedisConfig 已配 JSON 序列化器，
 * 含 @class 元信息，反序列化时自动还原类型）。
 *
 * <p><b>异常降级</b>：Redis 读/写异常一律静默回退原方法（cache 透明失效）。
 *
 * @author novel-generator
 */
@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class RedisCacheAspect {

    private final RedisTemplate<String, Object> redisTemplate;
    private final SpelKeyParser spelKeyParser;
    private final DelayedDoubleDeletePublisher delayedDoubleDeletePublisher;
    private final RedisCacheProperties properties;

    /**
     * 拦截 {@link RedisCacheable}（cache-aside 主流程）。
     */
    @Around("@annotation(redisCacheable)")
    public Object aroundCacheable(ProceedingJoinPoint pjp, RedisCacheable redisCacheable) throws Throwable {
        MethodSignature sig = (MethodSignature) pjp.getSignature();
        Method method = sig.getMethod();
        Object[] args = pjp.getArgs();
        String key = buildKey(redisCacheable.cacheName(), redisCacheable.key(), method, args);
        if (key == null) {
            // SpEL 解析失败（参数为 null 等），跳过 cache 走原方法
            log.debug("[RedisCacheAspect] @RedisCacheable key=null, skip cache. method={}", method.getName());
            return pjp.proceed();
        }

        // 1. cache hit
        try {
            Object cached = redisTemplate.opsForValue().get(key);
            if (cached != null) {
                log.debug("[RedisCacheAspect] HIT key={} method={}", key, method.getName());
                return cached;
            }
        } catch (Exception e) {
            log.warn("[RedisCacheAspect] Redis read failed (fallback to proceed): {}", e.getMessage());
        }

        // 2. cache miss → execute target method
        Object result = pjp.proceed();

        // 3. unless 判定（不缓存）
        if (redisCacheable.unless().length() > 0
                && spelKeyParser.evalUnless(redisCacheable.unless(), result)) {
            log.debug("[RedisCacheAspect] unless hit, skip write. key={}", key);
            return result;
        }

        // 4. write cache（null / 空集合 → 不写，避免 Redis 存 null 引起歧义）
        if (result == null) {
            log.debug("[RedisCacheAspect] result=null, skip write. key={}", key);
            return result;
        }
        try {
            long ttlSec = redisCacheable.ttl() > 0
                    ? redisCacheable.ttl()
                    : properties.getDefaultTtl().toSeconds();
            redisTemplate.opsForValue().set(key, result, Duration.ofSeconds(ttlSec));
            log.debug("[RedisCacheAspect] MISS → write key={} ttl={}s method={}", key, ttlSec, method.getName());
        } catch (Exception e) {
            log.warn("[RedisCacheAspect] Redis write failed (cache not persisted, OK): {}", e.getMessage());
        }
        return result;
    }

    /**
     * 拦截 {@link RedisCacheEvict}（延迟双删主流程）。
     */
    @Around("@annotation(redisCacheEvict)")
    public Object aroundEvict(ProceedingJoinPoint pjp, RedisCacheEvict redisCacheEvict) throws Throwable {
        MethodSignature sig = (MethodSignature) pjp.getSignature();
        Method method = sig.getMethod();
        Object[] args = pjp.getArgs();
        String key = buildKey(redisCacheEvict.cacheName(), redisCacheEvict.key(), method, args);
        if (key == null) {
            log.debug("[RedisCacheAspect] @RedisCacheEvict key=null, skip evict. method={}", method.getName());
            return pjp.proceed();
        }

        // 1. 同步删 cache（第一次删）
        try {
            Boolean deleted = redisTemplate.delete(key);
            log.debug("[RedisCacheAspect] EVICT key={} existed={} delay={} method={}",
                    key, deleted, redisCacheEvict.delay(), method.getName());
        } catch (Exception e) {
            log.warn("[RedisCacheAspect] Redis delete failed (will rely on TTL): {}", e.getMessage());
        }

        // 2. 执行原方法（改 DB）
        Object result = pjp.proceed();

        // 3. 延迟双删（投递任务到 ZSET，由 Scheduler 扫描执行）
        if (redisCacheEvict.delay()) {
            long delayMs = redisCacheEvict.delayMs() > 0
                    ? redisCacheEvict.delayMs()
                    : properties.getDefaultDelayMs();
            delayedDoubleDeletePublisher.scheduleEvict(key, delayMs);
        }

        return result;
    }

    // ==================== 工具 ====================

    private String buildKey(String cacheName, String spelKey, Method method, Object[] args) {
        try {
            String suffix = spelKeyParser.parseKey(spelKey, method, args);
            if (suffix == null) return null;
            String prefix = properties.getKeyPrefix() == null ? "" : properties.getKeyPrefix();
            // 注意：cacheName 已含完整前缀（如 "chat:recent"），不再追加冒号
            return prefix + cacheName + suffix;
        } catch (Exception e) {
            log.warn("[RedisCacheAspect] buildKey failed: cacheName={} spel={} err={}",
                    cacheName, spelKey, e.getMessage());
            return null;
        }
    }

    /**
     * 工具：根据注解找真实注解（兼容方法级 / 类级）。
     * 当前未启用（仅方法级），保留扩展点。
     */
    @SuppressWarnings("unused")
    private static <T extends java.lang.annotation.Annotation> T findAnnotation(
            Method method, Class<T> annotationType) {
        T a = AnnotationUtils.findAnnotation(method, annotationType);
        if (a != null) return a;
        return AnnotationUtils.findAnnotation(method.getDeclaringClass(), annotationType);
    }
}