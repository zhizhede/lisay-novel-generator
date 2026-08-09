package com.zzdzz.auth.shared.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;

/**
 * 访问令牌 Redis 缓存服务。
 *
 * <p><b>为什么需要这个缓存？</b><br>
 * 当前 JWT 是无状态的（HMAC-SHA256 签名 + 本地校验），理论上重启不丢登录态。
 * 但在以下场景下，纯 JWT 会导致用户被强制下线：
 * <ul>
 *   <li>JWT 签名密钥在重启 / 重新部署之间发生轮换（dev 环境、不同环境 .env）</li>
 *   <li>需要"立即生效"的用户封禁 / 角色变更 / 强制下线（无 token 黑名单支撑）</li>
 *   <li>希望跳过 HMAC 验签 CPU 开销，纯命中缓存即可放行</li>
 * </ul>
 *
 * <p><b>策略：Cache-Aside（旁路缓存）</b>
 * <ul>
 *   <li><b>登录 / 刷新</b>：签发 JWT 后，同步写入缓存，TTL = access token 剩余有效期</li>
 *   <li><b>AuthInterceptor</b>：先查缓存（hit → 直接放行）；未命中才走 JWT 验签并回填缓存</li>
 *   <li><b>登出 / 强制下线</b>：删除对应缓存键（即便 JWT 还没过期，下次请求也会被拒）</li>
 *   <li><b>Redis 不可用</b>：降级到纯 JWT 校验（缓存读 / 写异常均吞掉 WARN，不阻断业务）</li>
 * </ul>
 *
 * <p><b>键设计</b>：{@code auth:token:<sha256(token)>}——用 SHA-256 散列作 key：
 * <ul>
 *   <li>避免原始 token 明文落 Redis（运维 / dump 风险）</li>
 *   <li>统一 key 长度，便于内存估算</li>
 * </ul>
 *
 * <p><b>TTL 对齐</b>：写入时按 {@code expiresAtEpochMs - now} 算剩余时间，
 * 保证 Redis 自动过期与 JWT 失效时刻一致，无残留过期缓存。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TokenCacheService {

    private static final String KEY_PREFIX = "auth:token:";

    private static final String SHA256 = "SHA-256";

    private final StringRedisTemplate stringRedisTemplate;

    private final ObjectMapper objectMapper;

    /** 是否启用缓存（yml 可关，默认 true） */
    @Value("${auth.token-cache.enabled:true}")
    private boolean enabled;

    /**
     * 把 token → 用户上下文写入 Redis。
     *
     * @param token  原始 access token（仅用于哈希，绝不入 Redis）
     * @param entry  缓存条目
     * @return true=写入成功，false=Redis 不可用（已降级）
     */
    public boolean put(String token, TokenCacheEntry entry) {
        if (!enabled || token == null || entry == null) {
            return false;
        }
        long now = System.currentTimeMillis();
        long ttlMs = entry.getExpiresAtEpochMs() - now;
        if (ttlMs <= 0) {
            // 已过期 → 没必要写
            return false;
        }
        String key = buildKey(token);
        String json;
        try {
            json = objectMapper.writeValueAsString(entry);
        } catch (JsonProcessingException e) {
            log.warn("TokenCache serialize failed, skip cache write: {}", e.getMessage());
            return false;
        }
        try {
            stringRedisTemplate.opsForValue().set(key, json, Duration.ofMillis(ttlMs));
            log.debug("TokenCache PUT ok: userId={}, userType={}, ttlMs={}",
                    entry.getUserId(), entry.getUserType(), ttlMs);
            return true;
        } catch (DataAccessException e) {
            log.warn("TokenCache PUT failed (Redis 不可用，降级到 JWT 校验): {}", e.getMessage());
            return false;
        }
    }

    /**
     * 读取 token 对应的用户上下文。
     *
     * @return 命中返回 Optional&lt;Entry&gt;；未命中 / Redis 异常 / 反序列化失败均返回 empty
     */
    public Optional<TokenCacheEntry> get(String token) {
        if (!enabled || token == null) {
            return Optional.empty();
        }
        String key = buildKey(token);
        String json;
        try {
            json = stringRedisTemplate.opsForValue().get(key);
        } catch (DataAccessException e) {
            log.warn("TokenCache GET failed (Redis 不可用，降级到 JWT 校验): {}", e.getMessage());
            return Optional.empty();
        }
        if (json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(objectMapper.readValue(json, TokenCacheEntry.class));
        } catch (JsonProcessingException e) {
            log.warn("TokenCache deserialize failed, treat as miss: {}", e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * 主动失效某个 token 的缓存（用于登出 / 强制下线）。
     *
     * @return true=键存在并被删除；false=键不存在 / Redis 异常（不视为错误）
     */
    public boolean invalidate(String token) {
        if (!enabled || token == null) {
            return false;
        }
        String key = buildKey(token);
        try {
            Boolean deleted = stringRedisTemplate.delete(key);
            log.debug("TokenCache INVALIDATE: token={}, deleted={}", maskKey(key), deleted);
            return Boolean.TRUE.equals(deleted);
        } catch (DataAccessException e) {
            log.warn("TokenCache INVALIDATE failed (Redis 不可用): {}", e.getMessage());
            return false;
        }
    }

    // ============================ 便捷构造方法 ============================

    /**
     * 便捷构造：登录 / 刷新时一次性写入缓存。
     *
     * @param token      access token
     * @param userId     用户 ID
     * @param username   用户名
     * @param userType   ADMIN / CLIENT
     * @param roles      角色码列表
     * @param ttlMinutes 访问令牌有效期（分钟），与 jwt.access-expire-minutes 对齐
     */
    public void putOnIssue(String token, Long userId, String username, String userType,
                           List<String> roles, long ttlMinutes) {
        long expiresAt = System.currentTimeMillis() + Duration.ofMinutes(ttlMinutes).toMillis();
        TokenCacheEntry entry = TokenCacheEntry.builder()
                .userId(userId)
                .username(username)
                .userType(userType)
                .roles(roles)
                .expiresAtEpochMs(expiresAt)
                .build();
        put(token, entry);
    }

    // ============================ 内部工具 ============================

    private String buildKey(String token) {
        return KEY_PREFIX + sha256Hex(token);
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance(SHA256);
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 是 JDK 必带算法，到这里说明 JVM 异常
            throw new IllegalStateException("SHA-256 not available on this JVM", e);
        }
    }

    /** 脱敏后的 key，用于日志（保留前 16 + 后 8） */
    private static String maskKey(String key) {
        if (key == null || key.length() <= 24) {
            return "***";
        }
        return key.substring(0, 16) + "..." + key.substring(key.length() - 8);
    }
}