package com.zzdzz.auth.interceptor;

import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.jwt.JwtUtil;
import com.zzdzz.common.result.ResultCode;
import io.jsonwebtoken.Claims;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.List;
import java.util.Set;

/**
 * 认证拦截器：解析 JWT + 校验端权限。
 * <p>
 * URL 前缀 → userType 强制约束：
 * <ul>
 *   <li>/api/admin/** → userType=ADMIN</li>
 *   <li>/api/client/** → userType=CLIENT</li>
 * </ul>
 * 跨端访问会被拒（FORBIDDEN）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private final JwtUtil jwtUtil;

    @Value("${jwt.header}")
    private String headerName;

    @Value("${jwt.prefix}")
    private String prefix;

    /** 不需要登录的路径（公开接口） */
    private static final Set<String> WHITE_LIST = Set.of(
            "/api/health",
            "/api/auth/login",
            "/api/auth/register",
            "/api/auth/refresh",
            "/api/auth/health",
            // admin 端
            "/api/admin/login",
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

        String header = request.getHeader(headerName);
        if (header == null || !header.startsWith(prefix)) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }
        String token = header.substring(prefix.length()).trim();
        Claims claims = jwtUtil.parse(token);

        Long userId = Long.parseLong(claims.getSubject());
        String username = claims.get("username", String.class);
        String userType = claims.get("userType", String.class);
        List<String> roles = jwtUtil.parseRoles(claims);

        // 端权限校验：admin 接口必须有 ADMIN token，client 接口必须有 CLIENT token
        if (path.startsWith("/api/admin/") && !UserContext.TYPE_ADMIN.equals(userType)) {
            throw new BizException(ResultCode.FORBIDDEN, "需要管理员权限");
        }
        if (path.startsWith("/api/client/") && !UserContext.TYPE_CLIENT.equals(userType)) {
            throw new BizException(ResultCode.FORBIDDEN, "需要客户端登录");
        }

        UserContext.set(userId, username, userType, roles);
        log.debug("Auth pass: userId={}, username={}, userType={}, roles={}, path={}",
                userId, username, userType, roles, path);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        UserContext.clear();
    }
}
