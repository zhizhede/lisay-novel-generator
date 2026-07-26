package com.zzdzz.auth.client.controller;

import com.zzdzz.auth.client.api.form.RefreshReq;
import com.zzdzz.auth.client.api.form.RegisterReq;
import com.zzdzz.auth.client.api.vo.LoginResp;
import com.zzdzz.auth.client.service.ClientAuthService;
import com.zzdzz.auth.admin.api.form.LoginReq;
import com.zzdzz.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Client 端认证接口（白名单）。
 *
 * <p>当前端点：
 * <ul>
 *   <li>{@code POST /api/auth/login} - 用户登录</li>
 *   <li>{@code POST /api/auth/register} - 用户注册（注册成功后须再走一次 login 拿 token）</li>
 *   <li>{@code POST /api/auth/refresh} - 用 refresh token 换新 access token</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class ClientAuthController {

    private final ClientAuthService clientAuthService;

    @PostMapping("/login")
    public Result<LoginResp> login(@Valid @RequestBody LoginReq req, HttpServletRequest httpReq) {
        String ip = clientIp(httpReq);
        return Result.success(clientAuthService.login(req.getUsername(), req.getPassword(), null, ip));
    }

    @PostMapping("/register")
    public Result<Void> register(@Valid @RequestBody RegisterReq req) {
        clientAuthService.register(req);
        return Result.success();
    }

    @PostMapping("/refresh")
    public Result<LoginResp> refresh(@Valid @RequestBody RefreshReq req) {
        return Result.success(clientAuthService.refresh(req.getRefreshToken()));
    }

    private String clientIp(HttpServletRequest req) {
        String ip = req.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) return ip.split(",")[0].trim();
        return req.getRemoteAddr();
    }
}
