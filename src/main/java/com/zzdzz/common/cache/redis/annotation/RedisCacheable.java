package com.zzdzz.common.cache.redis.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明式 Redis 缓存注解（cache-aside 模式，P3 V2 基建，2026-07-30）。
 *
 * <p><b>项目级原则</b>：cache miss → DB → 回填 cache（详见
 * {@link com.zzdzz.common.cache.redis.support.RedisCacheProperties}）。
 *
 * <p><b>用法</b>：
 * <pre>
 *   {@code
 *   // 简化版：返回类型直接做 cache value（不指定 loader）
 *   @RedisCacheable(cacheName = "chat:recent", key = "#uid + ':' + #sessionId", ttl = 3600)
 *   public List<ChatMessageDO> listRecent(Long uid, Long sessionId, int limit) { ... }
 *
 *   // loader 模式：cache miss 时调外部函数回填（避免循环依赖 / 解耦复杂查询）
 *   @RedisCacheable(
 *       cacheName = "user:profile",
 *       key = "#userId",
 *       ttl = 600,
 *       loader = "@userService.loadProfile(#userId)"  // SpEL → 反射调 bean method
 *   )
 *   public UserProfile getProfile(Long userId) { ... }
 *   }
 * </pre>
 *
 * <p><b>工作流程</b>（{@code RedisCacheAspect} 拦截）：
 * <ol>
 *   <li>解析 SpEL key（注入方法参数 + 特殊变量如 #uid）</li>
 *   <li>Redis GET → 命中反序列化直接返回</li>
 *   <li>未命中 → 调 proceed() 拿到 DB 结果</li>
 *   <li>Redis SET EX ttl</li>
 *   <li>返回结果</li>
 * </ol>
 *
 * @author novel-generator
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RedisCacheable {

    /** Key 前缀（如 {@code "chat:recent"}），最终 key = {@code <prefix><globalPrefix><spelKey>}。 */
    String cacheName();

    /** SpEL 表达式拼出 key 后缀（如 {@code "#uid + ':' + #sessionId"}）。 */
    String key();

    /** TTL（秒），≤0 用 {@link com.zzdzz.common.cache.redis.support.RedisCacheProperties#getDefaultTtl()}。 */
    int ttl() default 0;

    /**
     * 缓存未命中时的回填函数（可选，SpEL）。
     * <p>典型场景：循环依赖（cache 在 a 包，DB 在 b 包，a 不能直接 import b 的 service）。
     * <p>格式 {@code "@beanName.methodName(#args...)"}，由 {@code SpelKeyParser} 解析。
     */
    String loader() default "";

    /**
     * 否定条件（SpEL 返回 true 时不缓存），如 {@code "#result == null || #result.isEmpty()"}。
     */
    String unless() default "";
}