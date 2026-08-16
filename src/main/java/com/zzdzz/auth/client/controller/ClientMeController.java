package com.zzdzz.auth.client.controller;

import com.zzdzz.auth.client.service.ClientMeService;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.result.Result;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Client 端"我的权限码"接口（避免与 ClientController.me() 路径冲突）。
 *
 * <p>前端调 {@code /api/client/me/permissions} 拉权限码列表，缓存到 localStorage。
 */
@RestController
@RequestMapping("/api/client/me")
@RequiredArgsConstructor
public class ClientMeController {

    private final ClientMeService clientMeService;

    /** 当前用户所有启用的 client 端权限码（去重 + 排序）。 */
    @GetMapping("/permissions")
    public Result<List<String>> myPermissions() {
        Set<String> codes = clientMeService.getMyPermissionCodes();
        return Result.success(codes.stream().sorted().collect(Collectors.toList()));
    }
}