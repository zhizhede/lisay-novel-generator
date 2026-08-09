package com.zzdzz.common.jwt;

import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

/**
 * JWT 工具：Access Token 生成与解析
 * <p>
 * Claims：
 * <ul>
 *   <li>sub = userId（String）</li>
 *   <li>username = 用户名</li>
 *   <li>userType = ADMIN / CLIENT（用于 AuthInterceptor 校验端权限）</li>
 *   <li>roles = 角色编码列表</li>
 *   <li>type = "access"</li>
 * </ul>
 */
@Slf4j
@Component
public class JwtUtil {

    @Value("${jwt.secret}")
    private String secret;

    @Value("${jwt.issuer}")
    private String issuer;

    @Value("${jwt.access-expire-minutes}")
    private long accessExpireMinutes;

    private SecretKey key;

    @PostConstruct
    void init() {
        byte[] bytes = secret.getBytes(StandardCharsets.UTF_8);
        if (bytes.length < 32) {
            throw new IllegalStateException("jwt.secret 长度至少 32 字节（256 位）");
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        log.info("JwtUtil 初始化完成, Access Token 有效期 {} 分钟", accessExpireMinutes);
    }

    /**
     * 生成 Access Token
     *
     * @param userId   用户 ID
     * @param username 用户名
     * @param userType ADMIN 或 CLIENT
     * @param roles    角色编码列表
     */
    public String generateAccessToken(Long userId, String username, String userType, List<String> roles) {
        Date now = new Date();
        Date exp = new Date(now.getTime() + accessExpireMinutes * 60_000L);
        return Jwts.builder()
                .issuer(issuer)
                .subject(String.valueOf(userId))
                .claim("username", username)
                .claim("userType", userType)
                .claim("roles", roles)
                .claim("type", "access")
                .issuedAt(now)
                .expiration(exp)
                .signWith(key)
                .compact();
    }

    /**
     * 解析 Token
     */
    public Claims parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (!"access".equals(claims.get("type", String.class))) {
                throw new BizException(ResultCode.TOKEN_INVALID, "非 Access Token");
            }
            return claims;
        } catch (io.jsonwebtoken.ExpiredJwtException e) {
            throw new BizException(ResultCode.TOKEN_EXPIRED);
        } catch (JwtException | IllegalArgumentException e) {
            throw new BizException(ResultCode.TOKEN_INVALID);
        }
    }

    /** 解析出 userId */
    public Long parseUserId(String token) {
        return Long.parseLong(parse(token).getSubject());
    }

    /** 解析出 userType（ADMIN / CLIENT） */
    public String parseUserType(Claims claims) {
        return claims.get("userType", String.class);
    }

    /** 解析出角色列表 */
    @SuppressWarnings("unchecked")
    public List<String> parseRoles(Claims claims) {
        Object roles = claims.get("roles");
        if (roles instanceof List<?> list) {
            return (List<String>) list;
        }
        return List.of();
    }

    /**
     * 暴露 access token 有效期（分钟），供 TokenCacheService 对齐 Redis TTL 用。
     *
     * <p>不要在外部凭"猜一个常量"写缓存，否则 Redis 与 JWT 失效时刻会脱钩。
     */
    public long getAccessExpireMinutes() {
        return accessExpireMinutes;
    }
}
