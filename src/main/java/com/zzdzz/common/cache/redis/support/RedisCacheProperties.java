package com.zzdzz.common.cache.redis.support;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Redis 缓存抽象层配置（P3 V2 cache-aside + 延迟双删基建，2026-07-30）。
 *
 * <p>项目级原则：cache miss → DB → 回填 cache；删除时延迟双删。
 * 所有需要 Redis 缓存的业务都通过 {@code @RedisCacheable} / {@code @RedisCacheEvict} 注解接入，
 * 默认参数由本类提供，业务级可按需覆盖。
 *
 * <p>YAML 配置示例：
 * <pre>
 * redis-cache:
 *   default-ttl: 3600                # 默认缓存 1 小时
 *   default-delay-ms: 500            # 默认延迟双删 500ms
 *   zset-key: "cache:delay:evict"    # 延迟任务 ZSET key
 *   scheduler-fixed-delay-ms: 100    # 延迟任务扫描间隔
 *   scan-batch-size: 100             # 每次扫描上限
 *   key-prefix: ""                   # 全局 key 前缀（可选）
 * </pre>
 *
 * @author novel-generator
 */
@Data
@Component
@ConfigurationProperties(prefix = "redis-cache")
public class RedisCacheProperties {

    /** 默认 TTL：1 小时。 */
    private Duration defaultTtl = Duration.ofHours(1);

    /** 默认延迟双删时长：500ms。 */
    private long defaultDelayMs = 500L;

    /** 延迟任务 ZSET key（存待删的 cache key + 执行时间戳）。 */
    private String zsetKey = "cache:delay:evict";

    /** 延迟任务调度间隔（{@code @Scheduled(fixedDelay)}）。 */
    private long schedulerFixedDelayMs = 100L;

    /** 每次扫描到期任务上限（防突发大批量）。 */
    private int scanBatchSize = 100;

    /** 全局 key 前缀（拼接在 cacheName 之前，可选）。 */
    private String keyPrefix = "";
}