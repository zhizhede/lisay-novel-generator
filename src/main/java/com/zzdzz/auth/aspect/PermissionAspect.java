package com.zzdzz.auth.aspect;

import com.zzdzz.auth.admin.persistence.mapper.AdminRolePermissionMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientRolePermissionMapper;
import com.zzdzz.auth.shared.dto.RolePermissionRow;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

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
 * ROLE_PERMISSIONS 在启动期从 DB 加载（@PostConstruct），
 * 单一来源原则 —— init-30/40/80/81 SQL 是唯一真理，Java 代码不再硬编码权限码。
 * <p>
 * 改绑定后调 {@link #reload()} 即可热重载（无需重启进程）。
 */
/**
 * [P3-2026-08-16 DEPRECATED] 已被 {@code com.zzdzz.auth.shared.aspect.SysPermissionAspect}
 * (标记 {@code @Primary}) 替代。本类保留作为 fallback —— Phase 2 期间
 * 新 Aspect 异常时可手动把 {@code @Primary} 摘掉回退到老路径。
 *
 * <p>Phase 4 才彻底删除本类。期间所有修改一律不接。</p>
 */
@Slf4j
@Aspect
@Component
@Deprecated
@RequiredArgsConstructor
public class PermissionAspect {

    private final AdminRolePermissionMapper adminRolePermissionMapper;
    private final ClientRolePermissionMapper clientRolePermissionMapper;

    /** 角色 → 权限码映射（admin 角色 + client 角色都塞进同一 map，code 命名空间隔离） */
    private static final Map<String, Set<String>> ROLE_PERMISSIONS = new ConcurrentHashMap<>();

    /**
     * 启动期加载一次。
     * <p>失败不抛异常 —— 启动时 DB 不可用也不阻塞进程，后续 reload() 可补救。
     */
    @PostConstruct
    public void init() {
        try {
            reload();
        } catch (Exception e) {
            log.error("[PermissionAspect] 启动期加载 ROLE_PERMISSIONS 失败，后续请调 reload() 重试", e);
        }
    }

    /**
     * 从 DB 重新加载 role-permission 映射。设计为幂等：可热重载。
     */
    public synchronized void reload() {
        Map<String, Set<String>> next = new ConcurrentHashMap<>();

        // 1) admin 角色 + admin 权限
        List<RolePermissionRow> adminRows = adminRolePermissionMapper.selectActiveRolePermissions();
        aggregate(next, adminRows, "admin");

        // 2) client 角色 + client 权限
        List<RolePermissionRow> clientRows = clientRolePermissionMapper.selectActiveRolePermissions();
        aggregate(next, clientRows, "client");

        // 3) 全量替换（swap semantics：先算完再替换，校验期不会看到空 map）
        ROLE_PERMISSIONS.clear();
        ROLE_PERMISSIONS.putAll(next);

        log.info("[PermissionAspect] ROLE_PERMISSIONS reload: {} 角色, {} 行（admin={}, client={}）",
                ROLE_PERMISSIONS.size(),
                adminRows.size() + clientRows.size(),
                adminRows.size(),
                clientRows.size());
    }

    private static void aggregate(Map<String, Set<String>> target, List<RolePermissionRow> rows, String tag) {
        Map<String, Set<String>> grouped = rows.stream().collect(
                Collectors.groupingBy(
                        RolePermissionRow::roleCode,
                        Collectors.mapping(RolePermissionRow::permCode, Collectors.toSet())
                )
        );
        for (Map.Entry<String, Set<String>> e : grouped.entrySet()) {
            target.put(e.getKey(), Set.copyOf(e.getValue()));
            log.debug("[PermissionAspect] {} role={} → {} perms", tag, e.getKey(), e.getValue().size());
        }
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
        List<String> roles = UserContext.getRoles();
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