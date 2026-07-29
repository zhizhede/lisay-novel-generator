package com.zzdzz.ai.cache;

import com.zzdzz.ai.persistence.entity.ChatMessageDO;
import com.zzdzz.ai.service.ChatMessageService;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * AI 对话短期记忆 Redis 缓存（P3 Day 3 Redis 增强，2026-07-30；P3 V2 Key 升级）。
 *
 * <p><b>策略</b>：cache-aside + write-through
 * <ul>
 *   <li>读路径：先查 Redis → 未命中查 DB 并回写 Redis</li>
 *   <li>写路径：append / saveAssistant 后由 Controller 调 {@link #onMessageAppended}，追加新消息到 cache 末尾</li>
 *   <li>删路径：会话/消息删除时调 {@link #invalidate}</li>
 * </ul>
 *
 * <p><b>Key 设计</b>：{@code chat:recent:{uid}:{sessionId}}
 * <ul>
 *   <li>uid 强制隔离：不同用户即使拿到对方 sessionId，Key 不匹配 → 直接 cache miss → 走 DB 权限校验</li>
 *   <li>Redis 层彻底闭环越权读取路径（旧版只靠 DB 兜底）</li>
 * </ul>
 *
 * <p><b>旧 Key 迁移</b>：{@code chat:recent:{sessionId}}（无 uid）—— 启动时扫描清理一次
 *
 * <p><b>Value</b>：List&lt;{@link ChatHistoryCacheItem}&gt;（最近 50 条，role+content 最小集）
 * <p><b>TTL</b>：1 小时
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

    /** 新版 Redis key 前缀（带 uid 隔离）。 */
    public static final String KEY_PREFIX = "chat:recent:";

    /** 旧版 Redis key 前缀（不带 uid，启动时一次性清理）。 */
    public static final String KEY_PREFIX_OLD = "chat:recent:";

    /** 默认 TTL：1 小时。 */
    public static final Duration TTL = Duration.ofHours(1);

    /** 缓存最大条数（最近 N 条）。 */
    public static final int MAX_LIMIT = 50;

    /** 启动时旧 key 扫描清理数量上限（防止意外扫描过大）。 */
    private static final long CLEANUP_MAX = 1000L;

    private final RedisTemplate<String, Object> redisTemplate;
    private final ChatMessageService chatMessageService;

    /**
     * 构造 cache key（uid + sessionId 联合隔离）。
     *
     * <p>这是整个类的安全门：调用方必须保证 uid 与 session 归属一致。
     * 写入时 uid 由 Controller 注入（已通过 Spring Security 校验）；
     * 读取时 uid 由 Controller 注入（同样已校验）→ uid 拼接后即使被另一用户拿到也走不进去。
     */
    public static String buildKey(Long uid, Long sessionId) {
        if (uid == null || sessionId == null) {
            throw new IllegalArgumentException("uid and sessionId required for cache key");
        }
        return KEY_PREFIX + uid + ":" + sessionId;
    }

    /**
     * 获取最近 N 条历史消息（升序：旧 → 新）。
     *
     * @param sessionId 会话 id
     * @param uid       当前用户 id（用于 Key 隔离 + DB 权限校验）
     * @param limit     调用方想要的条数（最终返回 ≤ cap，cap ≤ 50）
     * @return 历史消息列表；sessionId/uid 为空或权限不通过返回空列表
     */
    @SuppressWarnings("unchecked")
    public List<ChatMessageDO> getRecentMessages(Long sessionId, Long uid, int limit) {
        if (sessionId == null || uid == null) return Collections.emptyList();
        int cap = Math.min(Math.max(limit, 1), MAX_LIMIT);
        String key = buildKey(uid, sessionId);

        // 1. cache hit（Key 已带 uid，命中 = 该 uid 对该 session 有缓存）
        try {
            Object cached = redisTemplate.opsForValue().get(key);
            if (cached instanceof List<?> rawList && !rawList.isEmpty()) {
                List<ChatHistoryCacheItem> items = (List<ChatHistoryCacheItem>) rawList;
                log.debug("[ChatHistoryCache] HIT uid={} sessionId={} cachedSize={} returnedSize={}",
                        uid, sessionId, items.size(), Math.min(items.size(), cap));
                return items.stream()
                        .limit(cap)
                        .map(ChatHistoryCacheService::toDO)
                        .collect(Collectors.toList());
            }
        } catch (Exception e) {
            log.warn("[ChatHistoryCache] Redis read failed, fallback to DB: {}", e.getMessage());
        }

        // 2. cache miss → DB（取 MAX_LIMIT 条用于回填；DB 层会校验 session.userId == uid）
        List<ChatMessageDO> dbMsgs = chatMessageService.listRecentMessages(sessionId, uid, MAX_LIMIT);
        if (dbMsgs.isEmpty()) return dbMsgs;

        // 3. 回写 Redis（Key 带 uid，防止跨用户污染）
        try {
            List<ChatHistoryCacheItem> items = dbMsgs.stream()
                    .map(m -> new ChatHistoryCacheItem(m.getId(), m.getRole(), m.getContent()))
                    .collect(Collectors.toList());
            redisTemplate.opsForValue().set(key, items, TTL);
            log.debug("[ChatHistoryCache] MISS uid={} sessionId={} dbSize={} wroteCache=true",
                    uid, sessionId, items.size());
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
     * @param uid       当前用户 id（用于 Key 隔离）
     * @param sessionId 会话 id
     * @param msg       新消息（DB insert 后含 id）
     */
    @SuppressWarnings("unchecked")
    public void onMessageAppended(Long uid, Long sessionId, ChatMessageDO msg) {
        if (uid == null || sessionId == null || msg == null) return;
        String key = buildKey(uid, sessionId);
        try {
            Object cached = redisTemplate.opsForValue().get(key);
            if (!(cached instanceof List<?>)) {
                // cache miss → 不写，等下次 read 回填
                log.debug("[ChatHistoryCache] onAppend skip (cache absent) uid={} sessionId={} msgId={}",
                        uid, sessionId, msg.getId());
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
            log.debug("[ChatHistoryCache] onAppend uid={} sessionId={} msgId={} role={} newSize={}",
                    uid, sessionId, msg.getId(), msg.getRole(), items.size());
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
     *
     * @param uid       当前用户 id（用于 Key 隔离）
     * @param sessionId 会话 id
     */
    public void invalidate(Long uid, Long sessionId) {
        if (uid == null || sessionId == null) return;
        try {
            Boolean deleted = redisTemplate.delete(buildKey(uid, sessionId));
            log.debug("[ChatHistoryCache] invalidate uid={} sessionId={} existed={}",
                    uid, sessionId, deleted);
        } catch (Exception e) {
            log.warn("[ChatHistoryCache] invalidate failed (will expire naturally via TTL): {}", e.getMessage());
        }
    }

    /**
     * 启动时清理旧版无 uid 的 cache key（{@code chat:recent:{sessionId}}）。
     *
     * <p>判定：新 key 至少含 1 个 ':'（uid:sessionId），旧 key 只有 sessionId。
     * 因此旧 key = {@code chat:recent:} 后只有 1 段数字的 key。
     *
     * <p>扫描方式 SCAN（非 KEYS），避免阻塞 Redis；上限 CLEANUP_MAX 防止意外。
     */
    @PostConstruct
    public void cleanupLegacyKeys() {
        try {
            long deleted = 0;
            ScanOptions opts = ScanOptions.scanOptions()
                    .match(KEY_PREFIX_OLD + "*")
                    .count(200)
                    .build();
            try (Cursor<String> cursor = redisTemplate.scan(opts)) {
                while (cursor.hasNext() && deleted < CLEANUP_MAX) {
                    String k = cursor.next();
                    // 旧 key：chat:recent:{sessionId} → split 后 = ["chat","recent","{sessionId}"] 共 3 段
                    // 新 key：chat:recent:{uid}:{sessionId} → split 后 = ["chat","recent","{uid}","{sessionId}"] 共 4 段
                    if (k.split(":").length == 3) {
                        Boolean ok = redisTemplate.delete(k);
                        if (Boolean.TRUE.equals(ok)) deleted++;
                    }
                }
            }
            if (deleted > 0) {
                log.info("[ChatHistoryCache] startup cleanup: removed {} legacy keys (chat:recent:{}* without uid)", deleted);
            } else {
                log.debug("[ChatHistoryCache] startup cleanup: no legacy keys");
            }
        } catch (Exception e) {
            log.warn("[ChatHistoryCache] startup cleanup failed (will rely on TTL to expire legacy keys): {}",
                    e.getMessage());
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