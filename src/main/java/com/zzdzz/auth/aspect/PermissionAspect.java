package com.zzdzz.auth.aspect;

import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * 权限校验 AOP：拦截 {@link RequiresPermission}
 * <p>
 * 从 {@link UserContext#getRoles()} 的角色集合推导出该用户拥有的权限码。
 * <p>
 * 注意：admin 和 client 的角色是隔离的：
 * <ul>
 *   <li>admin 用户的角色只查 sys_admin_role_permission</li>
 *   <li>client 用户的角色只查 sys_client_role_permission</li>
 * </ul>
 * 这里用一份角色 → 权限码的内存映射（启动时从 DB 加载或硬编码与 init.sql 一致）。
 */
@Slf4j
@Aspect
@Component
public class PermissionAspect {

    /** 角色 → 权限码映射 */
    private static final java.util.Map<String, Set<String>> ROLE_PERMISSIONS = new java.util.concurrent.ConcurrentHashMap<>();

    static {
        // ============== Admin 端角色 ==============
        // SUPER_ADMIN：拥有所有 admin 权限
        ROLE_PERMISSIONS.put("SUPER_ADMIN", Set.of(
                "admin:user:list", "admin:user:create", "admin:user:update", "admin:user:delete",
                "admin:user:reset-password", "admin:user:assign-role",
                "admin:role:list", "admin:role:create", "admin:role:update", "admin:role:delete",
                "admin:role:assign-permission",
                "admin:novel:list", "admin:novel:review", "admin:dashboard"
        ));
        // ADMIN：除删用户外的常规管理权限
        ROLE_PERMISSIONS.put("ADMIN", Set.of(
                "admin:user:list", "admin:user:create", "admin:user:update",
                "admin:user:reset-password", "admin:user:assign-role",
                "admin:role:list",
                "admin:novel:list", "admin:novel:review", "admin:dashboard"
        ));
        // AUDITOR：只能看小说、审核、看仪表盘
        ROLE_PERMISSIONS.put("AUDITOR", Set.of(
                "admin:novel:list", "admin:novel:review", "admin:dashboard"
        ));

        // ============== Client 端角色 ==============
        ROLE_PERMISSIONS.put("USER", Set.of(
                "client:novel:list", "client:novel:create", "client:novel:update", "client:novel:delete",
                "client:chapter:list", "client:chapter:create"
        ));
        ROLE_PERMISSIONS.put("VIP", Set.of(
                "client:novel:list", "client:novel:create", "client:novel:update", "client:novel:delete",
                "client:chapter:list", "client:chapter:create",
                "vip:priority", "vip:no_daily_limit", "vip:advanced_model"
        ));
    }

    @Around("@annotation(com.zzdzz.common.annotation.RequiresPermission)")
    public Object check(ProceedingJoinPoint pjp) throws Throwable {
        Long userId = UserContext.getUserId();
        if (userId == null) {
            throw new BizException(ResultCode.UNAUTHORIZED);
        }

        MethodSignature signature = (MethodSignature) pjp.getSignature();
        Method method = signature.getMethod();
        RequiresPermission anno = method.getAnnotation(RequiresPermission.class);

        Set<String> owned = collectOwnedPermissions();
        log.debug("Permission check: userId={}, userType={}, owned={}, required={}",
                userId, UserContext.getUserType(), owned, anno.value());

        // value 单值
        if (!anno.value().isEmpty() && !owned.contains(anno.value())) {
            throw new BizException(ResultCode.FORBIDDEN, "缺少权限: " + anno.value());
        }
        // any（任一）
        if (anno.any().length > 0) {
            boolean hit = Arrays.stream(anno.any()).anyMatch(owned::contains);
            if (!hit) {
                throw new BizException(ResultCode.FORBIDDEN, "缺少任一权限: " + Arrays.toString(anno.any()));
            }
        }
        // all（全部）
        if (anno.all().length > 0) {
            boolean hit = Arrays.stream(anno.all()).allMatch(owned::contains);
            if (!hit) {
                throw new BizException(ResultCode.FORBIDDEN, "缺少全部权限: " + Arrays.toString(anno.all()));
            }
        }

        return pjp.proceed();
    }

    /** 从 UserContext 中的 roles 推导出权限码集合 */
    private Set<String> collectOwnedPermissions() {
        java.util.List<String> roles = UserContext.getRoles();
        if (roles == null || roles.isEmpty()) {
            return new HashSet<>();
        }
        Set<String> result = new HashSet<>();
        for (String role : roles) {
            Set<String> perms = ROLE_PERMISSIONS.get(role);
            if (perms != null) {
                result.addAll(perms);
            }
        }
        return result;
    }
}
