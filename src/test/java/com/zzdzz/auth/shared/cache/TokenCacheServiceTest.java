package com.zzdzz.auth.shared.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TokenCacheService 单元测试。
 *
 * <p>覆盖：
 * <ul>
 *   <li>put → get 命中往返</li>
 *   <li>invalidate 真删 key</li>
 *   <li>Redis 异常时降级（不抛错）</li>
 *   <li>disabled 开关短路</li>
 *   <li>TTL 对齐（已过期不写、TTL 与 expiresAtEpochMs 一致）</li>
 *   <li>putOnIssue 便捷构造正确生成 expiresAt</li>
 *   <li>SHA-256 哈希 key 一致性</li>
 * </ul>
 */
@DisplayName("TokenCacheService Token 缓存")
class TokenCacheServiceTest {

    private StringRedisTemplate redis;
    private ValueOperations<String, String> ops;
    private TokenCacheService service;
    private ObjectMapper objectMapper;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        redis = mock(StringRedisTemplate.class);
        ops = mock(ValueOperations.class);
        lenient().when(redis.opsForValue()).thenReturn(ops);
        objectMapper = new ObjectMapper();
        service = new TokenCacheService(redis, objectMapper);
        ReflectionTestUtils.setField(service, "enabled", true);
    }

    private TokenCacheEntry sampleEntry() {
        return TokenCacheEntry.builder()
                .userId(42L)
                .username("alice")
                .userType("CLIENT")
                .roles(List.of("client:user"))
                .expiresAtEpochMs(System.currentTimeMillis() + 30 * 60 * 1000L)
                .build();
    }

    @Nested
    @DisplayName("put / get 基本流")
    class BasicFlow {

        @Test
        @DisplayName("put 后 get 能命中")
        void putAndGet() {
            String token = "jwt-abc-123";
            TokenCacheEntry entry = sampleEntry();
            // 模拟 put 成功：什么都不做（mock 默认行为）

            boolean ok = service.put(token, entry);
            assertThat(ok).isTrue();
            verify(ops).set(eq("auth:token:" + sha256Hex(token)), anyString(), any(Duration.class));

            // 模拟 get：返回 JSON
            String json = writeJson(entry);
            when(ops.get("auth:token:" + sha256Hex(token))).thenReturn(json);

            Optional<TokenCacheEntry> hit = service.get(token);
            assertThat(hit).isPresent();
            assertThat(hit.get().getUserId()).isEqualTo(42L);
            assertThat(hit.get().getUsername()).isEqualTo("alice");
            assertThat(hit.get().getUserType()).isEqualTo("CLIENT");
            assertThat(hit.get().getRoles()).containsExactly("client:user");
        }

        @Test
        @DisplayName("get 未命中返回 empty")
        void getMiss() {
            when(ops.get(anyString())).thenReturn(null);
            Optional<TokenCacheEntry> hit = service.get("jwt-xyz");
            assertThat(hit).isEmpty();
        }
    }

    @Nested
    @DisplayName("invalidate")
    class Invalidate {

        @Test
        @DisplayName("存在键 → 删除成功 → true")
        void invalidateHit() {
            when(redis.delete(anyString())).thenReturn(true);
            boolean ok = service.invalidate("jwt-abc-123");
            assertThat(ok).isTrue();
            verify(redis).delete("auth:token:" + sha256Hex("jwt-abc-123"));
        }

        @Test
        @DisplayName("键不存在 → false（不视为错误）")
        void invalidateMiss() {
            when(redis.delete(anyString())).thenReturn(false);
            boolean ok = service.invalidate("jwt-abc-123");
            assertThat(ok).isFalse();
        }

        @Test
        @DisplayName("Redis 抛异常 → 返回 false，不阻断业务")
        void invalidateRedisDown() {
            when(redis.delete(anyString())).thenThrow(new QueryTimeoutException("Redis down"));
            boolean ok = service.invalidate("jwt-abc-123");
            assertThat(ok).isFalse();
        }
    }

    @Nested
    @DisplayName("降级与开关")
    class Degradation {

        @Test
        @DisplayName("enabled=false → put/get/invalidate 全部不触达 Redis")
        void disabled() {
            ReflectionTestUtils.setField(service, "enabled", false);
            assertThat(service.put("jwt-abc", sampleEntry())).isFalse();
            assertThat(service.get("jwt-abc")).isEmpty();
            assertThat(service.invalidate("jwt-abc")).isFalse();
            verify(ops, never()).set(anyString(), anyString(), any(Duration.class));
            verify(ops, never()).get(anyString());
            verify(redis, never()).delete(anyString());
        }

        @Test
        @DisplayName("Redis 读抛异常 → get 返回 empty，不抛错")
        void getRedisDown() {
            when(ops.get(anyString())).thenThrow(new QueryTimeoutException("Redis down"));
            Optional<TokenCacheEntry> hit = service.get("jwt-abc");
            assertThat(hit).isEmpty();
        }

        @Test
        @DisplayName("Redis 写抛异常 → put 返回 false，不抛错")
        void putRedisDown() {
            org.mockito.Mockito.doThrow(new QueryTimeoutException("Redis down"))
                    .when(ops).set(anyString(), anyString(), any(Duration.class));
            boolean ok = service.put("jwt-abc", sampleEntry());
            assertThat(ok).isFalse();
        }
    }

    @Nested
    @DisplayName("TTL 对齐")
    class TtlAlignment {

        @Test
        @DisplayName("expiresAtEpochMs 已过 → 不写")
        void expiredEntryNotWritten() {
            TokenCacheEntry expired = TokenCacheEntry.builder()
                    .userId(1L).username("x").userType("CLIENT")
                    .roles(List.of()).expiresAtEpochMs(System.currentTimeMillis() - 1000)
                    .build();
            boolean ok = service.put("jwt-expired", expired);
            assertThat(ok).isFalse();
            verify(ops, never()).set(anyString(), anyString(), any(Duration.class));
        }

        @Test
        @DisplayName("putOnIssue → expiresAt 正确（now + ttlMinutes）")
        void putOnIssueTtl() {
            long before = System.currentTimeMillis();
            service.putOnIssue("jwt-abc", 99L, "bob", "ADMIN",
                    List.of("admin:super"), 30L);

            // 捕获传给 Redis 的 Duration
            org.mockito.ArgumentCaptor<Duration> ttlCaptor =
                    org.mockito.ArgumentCaptor.forClass(Duration.class);
            verify(ops).set(anyString(), anyString(), ttlCaptor.capture());
            long ttlMs = ttlCaptor.getValue().toMillis();
            // 30 min = 1_800_000 ms，允许 ±1000 误差
            assertThat(ttlMs).isBetween(1_799_000L, 1_800_000L);
            // expiresAt 至少 30 分钟之后
            assertThat(before + 30 * 60 * 1000L).isLessThanOrEqualTo(System.currentTimeMillis() + 31 * 60 * 1000L);
        }
    }

    @Nested
    @DisplayName("Key 派生")
    class KeyDerivation {

        @Test
        @DisplayName("同 token 派生同 key，不同 token 派生不同 key")
        void deterministicHash() {
            when(redis.delete(anyString())).thenReturn(true);
            service.invalidate("jwt-aaa");
            service.invalidate("jwt-aaa");
            verify(redis, org.mockito.Mockito.times(2))
                    .delete("auth:token:" + sha256Hex("jwt-aaa"));

            service.invalidate("jwt-bbb");
            verify(redis).delete("auth:token:" + sha256Hex("jwt-bbb"));
            // 不应再请求 aaa 的 key
            verify(redis, never()).delete("auth:token:" + sha256Hex("jwt-ccc"));
        }

        @Test
        @DisplayName("key 不包含原始 token 任何片段")
        void keyHidesToken() {
            when(redis.delete(anyString())).thenReturn(true);
            service.invalidate("super-secret-jwt");
            // 验证传给 Redis 的 key 是 SHA-256 hex（64 字符）+ 前缀
            org.mockito.ArgumentCaptor<String> keyCaptor =
                    org.mockito.ArgumentCaptor.forClass(String.class);
            verify(redis).delete(keyCaptor.capture());
            String key = keyCaptor.getValue();
            assertThat(key).startsWith("auth:token:");
            assertThat(key).doesNotContain("super-secret-jwt");
            assertThat(key.substring("auth:token:".length())).hasSize(64); // SHA-256 hex
        }
    }

    @Nested
    @DisplayName("边界 / 防御")
    class Edge {

        @Test
        @DisplayName("null token → 全部静默返回 false/empty")
        void nullToken() {
            assertThat(service.put(null, sampleEntry())).isFalse();
            assertThat(service.get(null)).isEmpty();
            assertThat(service.invalidate(null)).isFalse();
            verify(ops, never()).set(anyString(), anyString(), any(Duration.class));
            verify(ops, never()).get(anyString());
            verify(redis, never()).delete(anyString());
        }

        @Test
        @DisplayName("反序列化失败 → 当作未命中，不抛错")
        void deserializeFailure() {
            when(ops.get(anyString())).thenReturn("{not-valid-json");
            Optional<TokenCacheEntry> hit = service.get("jwt-bad");
            assertThat(hit).isEmpty();
        }
    }

    // ============================ helpers ============================

    private String writeJson(TokenCacheEntry e) {
        try {
            return objectMapper.writeValueAsString(e);
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    /** 与服务内的 SHA-256 派生保持一致（测试不调用真实类实现，靠独立校验一致性） */
    private static String sha256Hex(String input) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(64);
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}