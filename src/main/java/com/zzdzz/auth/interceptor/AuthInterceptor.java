package com.zzdzz.auth.interceptor;

import com.zzdzz.auth.shared.cache.TokenCacheEntry;
import com.zzdzz.auth.shared.cache.TokenCacheService;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.jwt.JwtHeaderExtractor;
import com.zzdzz.common.jwt.JwtUtil;
import com.zzdzz.common.result.ResultCode;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 认证拦截器：解析 JWT + 校验端权限 + Token 缓存命中走旁路。
 *
 * <p><b>URL 前缀 → userType 强制约束</b>：
 * <ul>
 *   <li>/api/admin/** → userType=ADMIN</li>
 *   <li>/api/client/** → userType=CLIENT</li>
 * </ul>
 * 跨端访问会被拒（FORBIDDEN）。
 *
 * <p><b>Token 验证优先级（Cache-Aside 模式）</b>：
 * <ol>
 *   <li><b>Redis 缓存命中</b>：直接用缓存中的 userId / username / userType / roles
 *       —— 跳过 JWT 验签，也跳过 DB 查询，O(1) Redis 命中即放行</li>
 *   <li><b>缓存未命中 → 走 JWT 验签</b>：验签通过后<b>回填缓存</b>，并按端权限校验</li>
 *   <li><b>两者都失败</b>：抛 UNAUTHORIZED</li>
 * </ol>
 *
 * <p><b>缓存意义</b>：
 * <ul>
 *   <li>后台重启后 Redis（外部）仍保留登录态 → 用户无需重新登录</li>
 *   <li>JWT 签名密钥轮换期间，旧 token 也能通过缓存继续放行（直到 TTL 到期）</li>
 *   <li>支持主动失效：登出 / 强制下线只需 {@code TokenCacheService.invalidate(token)}，
 *       无需等 JWT 自然过期</li>
 * </ul>
 *
 * <p><b>降级策略</b>：Redis 不可用时 {@link TokenCacheService} 内部已吞掉异常返回 empty，
 * 此处走 JWT 验签兜底（不会因为 Redis 抖动阻断用户登录）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;
    private final TokenCacheService tokenCacheService;
    private final JwtHeaderExtractor jwtHeaderExtractor;

    /** 不需要登录的路径（公开接口） */
    private static final Set<String> WHITE_LIST = Set.of(
            "/api/health",
            "/api/auth/login",
            "/api/auth/register",
            "/api/auth/refresh",
            "/api/auth/health",
            // admin 端
            "/api/admin/login",
            "/api/admin/refresh",
            "/api/admin/health",
            // client 端
            "/api/client/health",
            // 公钥（前端拿 RSA 公钥，无需登录）
            "/api/public/password-config"
    );

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String path = request.getRequestURI();

        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (WHITE_LIST.contains(path)) {
            return true;
        }

        String token = jwtHeaderExtractor.extract(request).orElse(null);

        // ============ 0) 匿名放行：client 端无 token 直接放行 ============
        // 匿名用户可访问 AI 对话等无状态能力；需要登录的接口由 @RequireLogin 切面兜底拦截。
        // 注意：此处不调用 UserContext.set，UserContext.getUserId() 保持 null。
        if (token == null && path.startsWith("/api/client/")) {
            log.debug("Auth pass [ANONYMOUS]: path={}", path);
            return true;
        }
        if (token == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }

        // ============ 1) 优先查 Redis 缓存（Cache-Aside 命中） ============
        Optional<TokenCacheEntry> cached = tokenCacheService.get(token);
        if (cached.isPresent()) {
            TokenCacheEntry entry = cached.get();
            // 端权限校验：缓存里的 userType 同样要符合 URL 前缀
            if (path.startsWith("/api/admin/") && !UserContext.TYPE_ADMIN.equals(entry.getUserType())) {
                throw new BizException(ResultCode.FORBIDDEN, "需要管理员权限");
            }
            if (path.startsWith("/api/client/") && !UserContext.TYPE_CLIENT.equals(entry.getUserType())) {
                throw new BizException(ResultCode.FORBIDDEN, "需要客户端登录");
            }
            UserContext.set(entry.getUserId(), entry.getUsername(), entry.getUserType(), entry.getRoles());
            log.debug("Auth pass [CACHE HIT]: userId={}, userType={}, path={}",
                    entry.getUserId(), entry.getUserType(), path);
            return true;
        }

        // ============ 2) 缓存未命中 → 走 JWT 验签 ============
        Claims claims = jwtUtil.parse(token);
        Long userId = Long.parseLong(claims.getSubject());
        String username = claims.get("username", String.class);
        String userType = claims.get("userType", String.class);
        List<String> roles = jwtUtil.parseRoles(claims);

        // 端权限校验：缓存里的 userType 同样要符合 URL 前缀
        if (path.startsWith("/api/admin/") && !UserContext.TYPE_ADMIN.equals(userType)) {
            throw new BizException(ResultCode.FORBIDDEN, "需要管理员权限");
        }
        if (path.startsWith("/api/client/") && !UserContext.TYPE_CLIENT.equals(userType)) {
            throw new BizException(ResultCode.FORBIDDEN, "需要客户端登录");
        }

        // ============ 3) JWT 验签通过 → 回填缓存 ============
        tokenCacheService.putOnIssue(token, userId, username, userType, roles,
                jwtUtil.getAccessExpireMinutes());

        UserContext.set(userId, username, userType, roles);
        log.debug("Auth pass [JWT VERIFIED + CACHED]: userId={}, userType={}, path={}",
                userId, userType, path);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserContext.clear();
    }
}