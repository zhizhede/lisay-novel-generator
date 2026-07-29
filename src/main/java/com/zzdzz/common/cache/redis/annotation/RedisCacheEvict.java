package com.zzdzz.common.cache.redis.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明式 Redis 缓存清除注解（支持延迟双删，P3 V2 基建，2026-07-30）。
 *
 * <p><b>项目级原则</b>：删除时延迟双删（先删 cache → 改 DB → 异步延迟 N ms 再删 cache，
 * 覆盖并发脏写窗口）。
 *
 * <p><b>为什么需要延迟双删</b>：
 * <pre>
 *   时序问题（单删 cache）：
 *     t0: thread A 删 cache key K
 *     t1: thread B 读 cache → miss
 *     t2: thread B 读 DB → 拿到旧值（DB 还没改）
 *     t3: thread A 改 DB（commit）→ DB 是新值
 *     t4: thread B 写 cache → cache 是旧值（脏）
 *
 *   延迟双删修复：
 *     t0: thread A 删 cache key K          ← 第一次删
 *     t1: thread B 读 cache → miss
 *     t2: thread B 读 DB → 旧值
 *     t3: thread A 改 DB（commit）
 *     t4: thread B 写 cache → 旧值（脏）
 *     t5: thread A 延迟 500ms 后再删 K       ← 第二次删（覆盖脏写）
 * </pre>
 *
 * <p><b>用法</b>：
 * <pre>
 *   {@code
 *   // 同步删（不延迟）
 *   @RedisCacheEvict(cacheName = "user:profile", key = "#userId")
 *   public void deleteProfile(Long userId) { ... }
 *
 *   // 延迟双删（默认 500ms）
 *   @RedisCacheEvict(cacheName = "chat:recent", key = "#uid + ':' + #sessionId", delay = true)
 *   public void appendMessage(Long uid, Long sessionId, String content) { ... }
 *   }
 * </pre>
 *
 * @author novel-generator
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RedisCacheEvict {

    /** Key 前缀，必须与 {@code @RedisCacheable.cacheName} 一致才能精确清理。 */
    String cacheName();

    /** SpEL 表达式拼出 key 后缀。 */
    String key();

    /** 是否启用延迟双删（默认 true —— 项目级原则"删除时必须延迟双删"）。 */
    boolean delay() default true;

    /** 延迟时长（ms），≤0 用 {@link com.zzdzz.common.cache.redis.support.RedisCacheProperties#getDefaultDelayMs()}。 */
    long delayMs() default 0L;
}