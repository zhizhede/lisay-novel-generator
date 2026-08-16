package com.zzdzz.auth.shared.controller;

import com.zzdzz.auth.shared.aspect.SysPermissionAspect;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.result.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 共享角色-权限热重载端点（admin / client 共用，P3 RBAC v2 重构产物）。
 *
 * <p>[P3-2026-08-16] 替代老的 {@code AdminRoleController.reloadPermissionAspect()}
 * （仅 admin 端有入口，client 端必须重启后端才能感知绑定变更）。
 *
 * <h3>使用场景</h3>
 * <ul>
 *   <li>任何 client role 绑定变更（migrate-24 之类）后无需重启后端</li>
 *   <li>运营临时调整 role / permission 绑定后立即生效</li>
 *   <li>故障恢复：DB 修正数据后强制刷新内存</li>
 * </ul>
 *
 * <h3>权限要求</h3>
 * 当前仅 SUPER_ADMIN 角色可调用（最严格）。其他角色调用返回 403。
 *
 * <p>路径 {@code /api/sys/role/reload} 故意放在共享 {@code /api/sys/} 路径下，
 * 不区分 admin / client 前缀（参考 plan 决策 A：URL 前缀隔离是 userType
 * 决定的，但热重载端点是跨端操作，需要任意已登录 SUPER_ADMIN 调用）。
 */
@Slf4j
@RestController
@RequestMapping("/api/sys/role")
@RequiredArgsConstructor
public class SysRoleReloadController {

    private final SysPermissionAspect sysPermissionAspect;

    @PostMapping("/reload")
    public Result<Map<String, Object>> reload() {
        // 1) 权限校验：仅 SUPER_ADMIN 可调
        List<String> roles = UserContext.getRoles();
        if (roles == null || !roles.contains("SUPER_ADMIN")) {
            log.warn("[SysRoleReloadController] 热重载被拒，roles={}", roles);
            return Result.error(403, "需要 SUPER_ADMIN 角色");
        }

        // 2) 触发新 Aspect 的 reload()
        long t0 = System.currentTimeMillis();
        int totalPerms = sysPermissionAspect.reload();
        long costMs = System.currentTimeMillis() - t0;

        log.info("[SysRoleReloadController] reload OK by user={} costMs={}ms",
                UserContext.getUsername(), costMs);

        Map<String, Object> data = new HashMap<>();
        data.put("totalRoles", sysPermissionAspect.snapshot().size());
        data.put("totalPerms", totalPerms);
        data.put("costMs", costMs);
        return Result.success(data);
    }
}