package com.zzdzz.auth.admin.controller;

import com.zzdzz.auth.admin.api.vo.AdminLoginResp;
import com.zzdzz.auth.admin.service.AdminAuthService;
import com.zzdzz.auth.admin.api.form.LoginReq;
import com.zzdzz.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin 端认证接口（白名单，不需要 token）
 */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
public class AdminAuthController {

    private final AdminAuthService adminAuthService;

    @PostMapping("/login")
    public Result<AdminLoginResp> login(@Valid @RequestBody LoginReq req,
                                          HttpServletRequest httpReq) {
        String ip = clientIp(httpReq);
        return Result.success(adminAuthService.login(req.getUsername(), req.getPassword(), null, ip));
    }

    @GetMapping("/health")
    public Result<String> health() {
        return Result.success("admin-ok");
    }

    private String clientIp(HttpServletRequest req) {
        String ip = req.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) return ip.split(",")[0].trim();
        return req.getRemoteAddr();
    }
}
