package com.zzdzz.ai.cache;

import com.zzdzz.ai.persistence.entity.ChatMessageDO;
import com.zzdzz.ai.service.ChatMessageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * AI 对话短期记忆 Redis 缓存（P3 Day 3 Redis 增强，2026-07-30）。
 *
 * <p><b>策略</b>：cache-aside + write-through
 * <ul>
 *   <li>读路径：先查 Redis → 未命中查 DB 并回写 Redis</li>
 *   <li>写路径：append / saveAssistant 后由 Controller 调 {@link #onMessageAppended}，追加新消息到 cache 末尾</li>
 *   <li>删路径：会话/消息删除时调 {@link #invalidate}</li>
 * </ul>
 *
 * <p><b>为什么用 write-through 而不是 invalidate</b>：
 * <ul>
 *   <li>append/saveAssistant 后立即 invalidate → 下次 read 仍需回 DB，cache 永远无效</li>
 *   <li>write-through 让 cache 反映 append 后状态，下次 read 命中，少一次 DB IO</li>
 *   <li>cache miss 时 cache 不存在 → 跳过 append（下次 read 自然回填）</li>
 * </ul>
 *
 * <p><b>Key 设计</b>：{@code chat:recent:{sessionId}}
 * <p><b>Value</b>：List&lt;{@link ChatHistoryCacheItem}&gt;（最近 50 条，role+content 最小集）
 * <p><b>TTL</b>：1 小时（用户离线 1h 后重新从 DB 拉，避免 stale）
 *
 * <p><b>容量上限</b>：50 条 —— 超过则 trim 头部（保留最新）。
 *
 * <p><b>降级策略</b>：Redis 故障时静默回退 DB，调用方无感知。
 *
 * @author novel-generator
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatHistoryCacheService {

    /** Redis key 前缀。 */
    public static final String KEY_PREFIX = "chat:recent:";

    /** 默认 TTL：1 小时。 */
    public static final Duration TTL = Duration.ofHours(1);

    /** 缓存最大条数（最近 N 条）。 */
    public static final int MAX_LIMIT = 50;

    private final RedisTemplate<String, Object> redisTemplate;
    private final ChatMessageService chatMessageService;

    /**
     * 获取最近 N 条历史消息（升序：旧 → 新）。
     *
     * @param sessionId 会话 id
     * @param uid       当前用户 id（用于权限校验）
     * @param limit     调用方想要的条数（最终返回 ≤ cap，cap ≤ 50）
     * @return 历史消息列表；sessionId/uid 为空或权限不通过返回空列表
     */
    @SuppressWarnings("unchecked")
    public List<ChatMessageDO> getRecentMessages(Long sessionId, Long uid, int limit) {
        if (sessionId == null || uid == null) return Collections.emptyList();
        int cap = Math.min(Math.max(limit, 1), MAX_LIMIT);
        String key = KEY_PREFIX + sessionId;

        // 1. cache hit
        try {
            Object cached = redisTemplate.opsForValue().get(key);
            if (cached instanceof List<?> rawList && !rawList.isEmpty()) {
                List<ChatHistoryCacheItem> items = (List<ChatHistoryCacheItem>) rawList;
                log.debug("[ChatHistoryCache] HIT sessionId={} cachedSize={} returnedSize={}",
                        sessionId, items.size(), Math.min(items.size(), cap));
                return items.stream()
                        .limit(cap)
                        .map(ChatHistoryCacheService::toDO)
                        .collect(Collectors.toList());
            }
        } catch (Exception e) {
            log.warn("[ChatHistoryCache] Redis read failed, fallback to DB: {}", e.getMessage());
        }

        // 2. cache miss → DB（取 MAX_LIMIT 条用于回填）
        List<ChatMessageDO> dbMsgs = chatMessageService.listRecentMessages(sessionId, uid, MAX_LIMIT);
        if (dbMsgs.isEmpty()) return dbMsgs;

        // 3. 回写 Redis
        try {
            List<ChatHistoryCacheItem> items = dbMsgs.stream()
                    .map(m -> new ChatHistoryCacheItem(m.getId(), m.getRole(), m.getContent()))
                    .collect(Collectors.toList());
            redisTemplate.opsForValue().set(key, items, TTL);
            log.debug("[ChatHistoryCache] MISS sessionId={} dbSize={} wroteCache=true", sessionId, items.size());
        } catch (Exception e) {
            log.warn("[ChatHistoryCache] Redis write failed (cache miss but no write): {}", e.getMessage());
        }

        // 4. 返回 limit 条
        return dbMsgs.size() > cap ? dbMsgs.subList(0, cap) : dbMsgs;
    }

    /**
     * 消息追加时调（write-through）。把新消息追加到 cache 末尾；超过上限则 trim 头部。
     *
     * <p>如果 cache 不存在（从未 read 过或刚 invalidate），跳过本次 append —— 下次 read 会自然回填 DB 状态。
     *
     * @param sessionId 会话 id
     * @param msg       新消息（DB insert 后含 id）
     */
    @SuppressWarnings("unchecked")
    public void onMessageAppended(Long sessionId, ChatMessageDO msg) {
        if (sessionId == null || msg == null) return;
        String key = KEY_PREFIX + sessionId;
        try {
            Object cached = redisTemplate.opsForValue().get(key);
            if (!(cached instanceof List<?>)) {
                // cache miss → 不写，等下次 read 回填
                log.debug("[ChatHistoryCache] onAppend skip (cache absent) sessionId={} msgId={}",
                        sessionId, msg.getId());
                return;
            }
            List<ChatHistoryCacheItem> items = (List<ChatHistoryCacheItem>) cached;
            items.add(new ChatHistoryCacheItem(msg.getId(), msg.getRole(), msg.getContent()));
            if (items.size() > MAX_LIMIT) {
                // trim 头部：保留最新 MAX_LIMIT 条
                List<ChatHistoryCacheItem> trimmed = new ArrayList<>(
                        items.subList(items.size() - MAX_LIMIT, items.size()));
                items = trimmed;
            }
            redisTemplate.opsForValue().set(key, items, TTL);
            log.debug("[ChatHistoryCache] onAppend sessionId={} msgId={} role={} newSize={}",
                    sessionId, msg.getId(), msg.getRole(), items.size());
        } catch (Exception e) {
            log.warn("[ChatHistoryCache] onAppend failed (cache may be inconsistent; will re-fill on next read): {}",
                    e.getMessage());
        }
    }

    /**
     * 使会话缓存失效。仅在以下场景调：
     * <ul>
     *   <li>删除整个会话</li>
     *   <li>删除会话内某条历史消息（避免脏读）</li>
     *   <li>手工 refresh cache</li>
     * </ul>
     *
     * <p>普通 append 不调本方法 —— 由 {@link #onMessageAppended} 增量更新。
     */
    public void invalidate(Long sessionId) {
        if (sessionId == null) return;
        try {
            Boolean deleted = redisTemplate.delete(KEY_PREFIX + sessionId);
            log.debug("[ChatHistoryCache] invalidate sessionId={} existed={}", sessionId, deleted);
        } catch (Exception e) {
            log.warn("[ChatHistoryCache] invalidate failed (will expire naturally via TTL): {}", e.getMessage());
        }
    }

    /** 工具：从 cache item 还原 DO 最小字段（其他字段允许 null，调用方只用 role+content+id）。 */
    private static ChatMessageDO toDO(ChatHistoryCacheItem ci) {
        ChatMessageDO m = new ChatMessageDO();
        m.setId(ci.getId());
        m.setRole(ci.getRole());
        m.setContent(ci.getContent());
        return m;
    }
}