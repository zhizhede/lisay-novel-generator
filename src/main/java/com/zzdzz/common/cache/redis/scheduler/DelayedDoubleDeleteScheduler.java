package com.zzdzz.common.cache.redis.scheduler;

import com.zzdzz.common.cache.redis.support.RedisCacheProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * 延迟双删调度器（P3 V2 基建，2026-07-30）。
 *
 * <p>定时扫描 {@link RedisCacheProperties#getZsetKey()}，执行到期的 cache key 删除任务。
 *
 * <p><b>调度间隔</b>：{@link RedisCacheProperties#getSchedulerFixedDelayMs()}（默认 100ms）。
 *
 * <p><b>执行流程</b>：
 * <ol>
 *   <li>ZRANGEBYSCORE 0 → now 取到期任务（上限 scanBatchSize）</li>
 *   <li>遍历执行 Redis DELETE</li>
 *   <li>ZREM 清理已执行任务</li>
 * </ol>
 *
 * <p><b>序列化器</b>：用 {@link StringRedisTemplate}（member 是字符串 key，不能被 JSON 序列化器误解析）。
 *
 * @author novel-generator
 */
@Slf4j
@Component
@ConditionalOnProperty(value = "redis-cache.scheduler-enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class DelayedDoubleDeleteScheduler {

    private final StringRedisTemplate stringRedisTemplate;
    private final RedisCacheProperties properties;

    /**
     * 定时扫描 + 执行延迟删除任务。
     * {@code fixedDelay}（上次执行完到下次开始）而非 {@code fixedRate}（防止重入）。
     */
    @Scheduled(fixedDelayString = "${redis-cache.scheduler-fixed-delay-ms:100}")
    public void scanAndExecute() {
        String zsetKey = properties.getZsetKey();
        long now = System.currentTimeMillis();
        int batch = properties.getScanBatchSize();
        try {
            Set<String> dueTasks = stringRedisTemplate.opsForZSet().rangeByScore(zsetKey, 0, now, 0, batch);
            if (dueTasks == null || dueTasks.isEmpty()) return;

            int executed = 0;
            for (String key : dueTasks) {
                if (key == null || key.isEmpty()) continue;
                try {
                    Boolean deleted = stringRedisTemplate.delete(key);
                    stringRedisTemplate.opsForZSet().remove(zsetKey, key);
                    executed++;
                    log.debug("[DelayedDoubleDeleteScheduler] executed key={} deleted={}", key, deleted);
                } catch (Exception e) {
                    // 单个 key 失败不影响其他
                    log.warn("[DelayedDoubleDeleteScheduler] delete failed key={} err={}", key, e.getMessage());
                }
            }
            if (executed > 0) {
                log.debug("[DelayedDoubleDeleteScheduler] batch executed count={} zsetKey={}", executed, zsetKey);
            }
        } catch (Exception e) {
            log.warn("[DelayedDoubleDeleteScheduler] scan failed (will retry next tick): {}", e.getMessage());
        }
    }
}