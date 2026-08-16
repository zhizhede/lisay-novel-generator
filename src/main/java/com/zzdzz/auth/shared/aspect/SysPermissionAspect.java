package com.zzdzz.auth.shared.aspect;

import com.zzdzz.auth.shared.dto.RolePermissionRow;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.auth.shared.persistence.mapper.SysRolePermissionMapper;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 共享权限校验切面（读取 sys_role_permission 合并后的新表）。
 *
 * <p>[P3-2026-08-16] P3 RBAC v2 重构的 Phase 2 产物。替代
 * {@link com.zzdzz.auth.aspect.PermissionAspect} 老 Aspect（{@code PermissionAspect.java}）。
 *
 * <h3>关键差异</h3>
 * <ul>
 *   <li>单次 SQL：{@link SysRolePermissionMapper#selectActiveRolePermissions()} 从合并后的
 *       {@code sys_role_permission} 一张表拉所有 role-permission 关系</li>
 *   <li>内存 Map：与老 Aspect 同样的 {@code Map<roleCode, Set<permCode>>} 结构，admin / client
 *       两端数据在同一 Map（role_code 跨端共享命名空间，决策 C）</li>
 *   <li>{@code @Primary} 优先被 Spring 注入；老 Aspect 标 {@code @Deprecated} 作为 fallback，
 *       Phase 3 全部切完后删除</li>
 *   <li>提供 {@link #reload()} 公开方法，可由 {@code SysRoleReloadController} 热重载</li>
 * </ul>
 *
 * <p>{@link #ROLE_PERMISSIONS} 是进程级缓存，DB 改了不调 {@link #reload()} 不生效。
 *
 * <p>Phase 2 切点：Aspect 自动 {@code @PostConstruct} 启动期从 DB 加载，老 Aspect 标 deprecated
 * 不再被 Spring 注入。Phase 4 才彻底删除老 Aspect 类。
 */
@Slf4j
@Aspect
@Component
@Primary  // 优先于老 PermissionAspect
@Order(1)
@RequiredArgsConstructor
public class SysPermissionAspect {

    private final SysRolePermissionMapper sysRolePermissionMapper;

    /**
     * role_code → perm_code 集合。线程安全，replace-on-reload 策略。
     * Key：角色 code（跨端共享，如 SUPER_ADMIN / USER）。
     * Value：权限 code 集合（跨端共享，如 ai:model:test）。
     */
    private final ConcurrentHashMap<String, Set<String>> ROLE_PERMISSIONS = new ConcurrentHashMap<>();

    /**
     * 启动期一次性加载（替代老的 PermissionAspect.init()）。
     */
    @PostConstruct
    public void init() {
        reload();
    }

    /**
     * 热重载：从合并后的 sys_role_permission 重新加载整个内存 Map。
     *
     * <p>替代老 Aspect 的 reload()（仅 admin 端有调用入口）。Phase 2 的
     * {@code SysRoleReloadController} 给 admin / client 共用。
     */
    public synchronized int reload() {
        java.util.List<RolePermissionRow> rows = sysRolePermissionMapper.selectActiveRolePermissions();
        ConcurrentHashMap<String, Set<String>> next = new ConcurrentHashMap<>();
        for (RolePermissionRow row : rows) {
            next.computeIfAbsent(row.roleCode(), k -> ConcurrentHashMap.newKeySet()).add(row.permCode());
        }
        int totalPerms = next.values().stream().mapToInt(Set::size).sum();
        ROLE_PERMISSIONS.clear();
        ROLE_PERMISSIONS.putAll(next);
        log.info("[SysPermissionAspect] reload OK ({} roles, {} total perms)", next.size(), totalPerms);
        return totalPerms;
    }

    /**
     * 公开只读视图（用于测试 / 健康检查）。
     */
    public java.util.Map<String, Set<String>> snapshot() {
        return java.util.Map.copyOf(ROLE_PERMISSIONS);
    }

    @Around("@annotation(requiresPermission)")
    public Object check(ProceedingJoinPoint pjp, RequiresPermission requiresPermission) throws Throwable {
        // 1. 取当前角色集合（UserContext 由 AuthInterceptor 写入）
        List<String> currentRoles = UserContext.getRoles();
        if (currentRoles == null || currentRoles.isEmpty()) {
            throw new BizException(ResultCode.FORBIDDEN, "缺少角色，无法校验权限");
        }

        // 2. 收集当前用户在 ROLE_PERMISSIONS 里能匹配的所有权限码
        String required = requiresPermission.value();
        boolean allowed = currentRoles.stream()
                .map(ROLE_PERMISSIONS::get)
                .filter(java.util.Objects::nonNull)
                .flatMap(Set::stream)
                .anyMatch(required::equals);

        if (!allowed) {
            log.warn("[SysPermissionAspect] denied required={} roles={}", required, currentRoles);
            throw new BizException(ResultCode.FORBIDDEN,
                    "缺少权限: " + required);
        }
        return pjp.proceed();
    }
}