package com.zzdzz.auth.admin.controller;

import com.zzdzz.auth.admin.service.AdminMeService;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Admin 端"我"接口（已登录，需要 token）。
 *
 * <p>提供：
 * <ul>
 *   <li>{@code GET /api/admin/me} — 当前用户基础信息（userId / username / roles）</li>
 *   <li>{@code GET /api/admin/me/permissions} — 当前用户所有 admin 权限码</li>
 * </ul>
 *
 * <p>前端在登录后 / 路由守卫中调一次缓存到 localStorage，
 * 用于 router beforeEach 权限校验 + Layout 侧边栏菜单按权限过滤。
 *
 * @author novel-generator
 * @since P4 D-14 续
 */
@RestController
@RequestMapping("/api/admin/me")
@RequiredArgsConstructor
public class AdminMeController {

    private final AdminMeService adminMeService;

    /** 当前用户基础信息（userId / username / userType / roles）。 */
    @GetMapping
    public Result<Map<String, Object>> me() {
        Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("userId", UserContext.getUserId());
        body.put("username", UserContext.getUsername());
        body.put("userType", UserContext.getUserType());
        body.put("roles", UserContext.getRoles());
        return Result.success(body);
    }

    /** 当前用户所有启用的 admin 端权限码（去重 + 排序）。 */
    @GetMapping("/permissions")
    public Result<List<String>> myPermissions() {
        return Result.success(adminMeService.getMyPermissionCodes());
    }
}