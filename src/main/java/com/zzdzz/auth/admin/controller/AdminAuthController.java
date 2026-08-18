package com.zzdzz.auth.admin.controller;

import com.zzdzz.auth.admin.api.form.LoginReq;
import com.zzdzz.auth.admin.api.form.RefreshReq;
import com.zzdzz.auth.admin.api.vo.AdminLoginResp;
import com.zzdzz.auth.admin.service.AdminAuthService;
import com.zzdzz.auth.shared.cache.TokenCacheService;
import com.zzdzz.auth.shared.service.SharedRefreshTokenService;
import com.zzdzz.common.jwt.JwtHeaderExtractor;
import com.zzdzz.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin 端认证接口（登录与登出；登录在白名单，登出需登录态）。
 *
 * <p>注意：{@code /api/admin/health} 已在 {@code HealthController} 统一提供，
 * 此处不再重复声明，避免路由冲突。
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminAuthController {

    private final AdminAuthService adminAuthService;
    private final SharedRefreshTokenService refreshTokenService;
    private final TokenCacheService tokenCacheService;
    private final JwtHeaderExtractor jwtHeaderExtractor;

    @PostMapping("/login")
    public Result<AdminLoginResp> login(@Valid @RequestBody LoginReq req,
                                         HttpServletRequest httpReq) {
        String ip = clientIp(httpReq);
        return Result.success(adminAuthService.login(req.getUsername(), req.getPassword(), null, ip));
    }

    /**
     * 用 Refresh Token 换发新 token（白名单内，供前端自动续期）。
     *
     * <p>access token 默认 30 分钟过期，前端拦截器在收到 token 失效响应时
     * 调用本接口静默续期，成功即重放原请求，避免用户被强制登出。
     */
    @PostMapping("/refresh")
    public Result<AdminLoginResp> refresh(@Valid @RequestBody RefreshReq req) {
        return Result.success(adminAuthService.refresh(req.getRefreshToken()));
    }

    /**
     * 登出：双清（access token 缓存 + refresh token 撤销）。
     *
     * <p>本端点必须经过 AuthInterceptor，因此走到这里时已经验证过 token。
     * 此时再做一次"主动失效"：
     * <ol>
     *   <li>从当前请求头拿 token，删除 Redis 中对应缓存条目</li>
     *   <li>撤销本端本用户所有 refresh token（防止刷新接口重新签发）</li>
     * </ol>
     *
     * <p>这样即使后台仍然在跑，别人拿着这个 token 也会被拒（缓存查不到 → JWT 仍有效，
     * 但若 JWT 也已加入二次校验或后续切换到强制黑名单策略也能无缝衔接）。
     */
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        jwtHeaderExtractor.extract(request).ifPresent(tokenCacheService::invalidate);
        refreshTokenService.revokeAllForCurrent();
        return Result.success();
    }

    private String clientIp(HttpServletRequest req) {
        String ip = req.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) return ip.split(",")[0].trim();
        return req.getRemoteAddr();
    }
}