package com.zzdzz.auth.client.startup;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.auth.client.persistence.entity.ClientPermissionDO;
import com.zzdzz.auth.client.persistence.entity.ClientRoleDO;
import com.zzdzz.auth.client.persistence.entity.ClientRolePermissionDO;
import com.zzdzz.auth.client.persistence.mapper.ClientPermissionMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientRolePermissionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 客户端 default data initializer — 启动时兜底建数据。
 *
 * <p><b>修复 register() 强依赖 init SQL 的缺陷</b>。
 * 之前 {@code ClientAuthService.register()} 假设 {@code sys_client_role} 已经有
 * code='USER' 的角色；假设 {@code sys_client_role_permission} 已绑 ai:client-* 权限。
 * 如果 init-30 / init-81 没跑过，register() 会直接抛 INTERNAL_ERROR，新用户注册失败。
 *
 * <p>本类在 Spring Boot 启动时（@Order(1) 最早跑）兜底建数据：
 * <ul>
 *   <li>{@code sys_client_role} → 补 USER / VIP 两个角色</li>
 *   <li>{@code sys_client_permission} → 补 ai:client-* 权限码（id 由 MyBatis-Plus ASSIGN_ID 生成，<b>不硬编码</b>）</li>
 *   <li>{@code sys_client_role_permission} → 把 USER 角色绑上所有 ai:client-* 权限</li>
 * </ul>
 *
 * <p><b>完全 idempotent：按 code 判存在，按 code 判绑定，跳过已存在项</b>。
 * 多次启动、init SQL 已跑 / 没跑 / 部分跑都安全。
 *
 * <p>与 {@code db/init/init-*.sql} 协作而非替代：SQL 跑过 → 启动跳过；SQL 没跑 → 启动补。
 */
@Component
@Order(1)
@RequiredArgsConstructor
@Slf4j
public class ClientDataInitializer implements CommandLineRunner {

    private final ClientRoleMapper clientRoleMapper;
    private final ClientPermissionMapper clientPermissionMapper;
    private final ClientRolePermissionMapper clientRolePermissionMapper;

    // ============================================================
    // 1. 兜底 2 个角色（USER / VIP）
    // ============================================================

    private void ensureRoles() {
        ensureRole("USER", "Normal User", "normal user permissions", 1);
        ensureRole("VIP",  "VIP User",     "vip user extended permissions", 2);
    }

    private void ensureRole(String code, String name, String desc, int sortOrder) {
        if (existsRoleByCode(code)) {
            return;
        }
        ClientRoleDO role = new ClientRoleDO();
        role.setCode(code);
        role.setName(name);
        role.setDescription(desc);
        role.setSortOrder(sortOrder);
        role.setStatus((short) 1);
        clientRoleMapper.insert(role);
        log.info("[ClientDataInitializer] 插入角色: id={}, code={}", role.getId(), code);
    }

    private boolean existsRoleByCode(String code) {
        return clientRoleMapper.selectCount(
                new LambdaQueryWrapper<ClientRoleDO>()
                        .eq(ClientRoleDO::getCode, code)
                        .eq(ClientRoleDO::getDeleted, (short) 0)
        ) > 0;
    }

    // ============================================================
    // 2. 兜底 ai:client-* 权限码（id 走 ASSIGN_ID，不硬编码）
    // ============================================================

    /** 权限码定义：只声明 code+name，id 由 MyBatis-Plus ASSIGN_ID 自动生成 */
    private record PermDef(String code, String name) {}

    /**
     * 兜底权限码清单。
     *
     * <p>新增权限码时，只需在此处加一行（按字母序排列）。id 自动生成，避免与 init SQL 已有 id 冲突。
     *
     * <p>当前覆盖范围（与 {@code init-81-client-ai-config-permissions.sql} 对齐，并补齐 2 个 init-81 漏的）：
     * <ul>
     *   <li>ai:client-provider:*  6 个（list / create / update / delete / toggle / test）</li>
     *   <li>ai:client-model:*     5 个（list / create / update / delete / toggle）</li>
     * </ul>
     */
    private static final java.util.List<PermDef> ALL_PERMS = java.util.List.of(
            new PermDef("ai:client-model:create",    "创建客户端 AI 模型"),
            new PermDef("ai:client-model:delete",    "删除客户端 AI 模型"),
            new PermDef("ai:client-model:list",      "查询客户端 AI 模型"),
            new PermDef("ai:client-model:toggle",    "启用/禁用 AI 模型"),
            new PermDef("ai:client-model:update",    "更新客户端 AI 模型"),
            new PermDef("ai:client-provider:create", "创建客户端 AI 服务商"),
            new PermDef("ai:client-provider:delete", "删除客户端 AI 服务商"),
            new PermDef("ai:client-provider:list",   "查询客户端 AI 服务商"),
            new PermDef("ai:client-provider:test",   "测试客户端 AI 服务商"),
            new PermDef("ai:client-provider:toggle", "启用/禁用 AI 服务商"),
            new PermDef("ai:client-provider:update", "更新客户端 AI 服务商")
    );

    private void ensurePermissions() {
        for (PermDef def : ALL_PERMS) {
            if (existsPermissionByCode(def.code())) {
                continue;
            }
            ClientPermissionDO perm = new ClientPermissionDO();
            // 不设 id → 由 MyBatis-Plus MetaObjectHandler / DB sequence 自动生成
            perm.setCode(def.code());
            perm.setName(def.name());
            perm.setStatus((short) 1);
            clientPermissionMapper.insert(perm);
            log.info("[ClientDataInitializer] 插入权限: id={}, code={}", perm.getId(), def.code());
        }
    }

    private boolean existsPermissionByCode(String code) {
        return clientPermissionMapper.selectCount(
                new LambdaQueryWrapper<ClientPermissionDO>()
                        .eq(ClientPermissionDO::getCode, code)
                        .eq(ClientPermissionDO::getDeleted, (short) 0)
        ) > 0;
    }

    // ============================================================
    // 3. 兜底 USER 角色 ↔ ai:client-* 权限的绑定
    // ============================================================

    private void ensureRolePermissionBindings() {
        ClientRoleDO userRole = clientRoleMapper.selectOne(
                new LambdaQueryWrapper<ClientRoleDO>()
                        .eq(ClientRoleDO::getCode, "USER")
                        .eq(ClientRoleDO::getDeleted, (short) 0));
        if (userRole == null) {
            // 极端情况：上面 ensureRoles() 失败。日志告警即可，不抛错避免影响应用启动
            log.warn("[ClientDataInitializer] USER 角色仍不存在，跳过 role_permission 绑定");
            return;
        }

        int bound = 0;
        for (PermDef def : ALL_PERMS) {
            // 按 code 查 perm 的实际 id（不能用 ALL_PERMS 里的硬编码 id — 已删除）
            ClientPermissionDO perm = clientPermissionMapper.selectOne(
                    new LambdaQueryWrapper<ClientPermissionDO>()
                            .eq(ClientPermissionDO::getCode, def.code())
                            .eq(ClientPermissionDO::getDeleted, (short) 0));
            if (perm == null) {
                log.warn("[ClientDataInitializer] 权限码 {} 不存在，跳过绑定", def.code());
                continue;
            }
            if (existsRolePermission(userRole.getId(), perm.getId())) {
                continue;
            }
            ClientRolePermissionDO rp = new ClientRolePermissionDO();
            rp.setRoleId(userRole.getId());
            rp.setPermissionId(perm.getId());
            rp.setStatus((short) 1);
            clientRolePermissionMapper.insert(rp);
            bound++;
        }
        log.info("[ClientDataInitializer] USER 角色新增绑定 {} 条 ai:client-* 权限", bound);
    }

    private boolean existsRolePermission(Long roleId, Long permId) {
        return clientRolePermissionMapper.selectCount(
                new LambdaQueryWrapper<ClientRolePermissionDO>()
                        .eq(ClientRolePermissionDO::getRoleId, roleId)
                        .eq(ClientRolePermissionDO::getPermissionId, permId)
                        .eq(ClientRolePermissionDO::getDeleted, (short) 0)
        ) > 0;
    }

    // ============================================================
    // 入口
    // ============================================================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void run(String... args) {
        log.info("[ClientDataInitializer] 开始兜底检查 client 端 default 数据 ...");
        ensureRoles();
        ensurePermissions();
        ensureRolePermissionBindings();
        log.info("[ClientDataInitializer] 兜底检查完成");
    }
}