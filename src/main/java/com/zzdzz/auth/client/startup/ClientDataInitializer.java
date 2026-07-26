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

import java.util.List;

/**
 * 客户端 default data initializer — 启动时兜底建数据。
 *
 * <p><b>修复 register() 强依赖 init SQL 的缺陷</b>。
 * 之前 {@code ClientAuthService.register()} 假设 {@code sys_client_role} 已经有
 * code='USER' 的角色；假设 {@code sys_client_role_permission} 已绑 11 个 ai:client-* 权限。
 * 如果 init-30 / init-81 没跑过，register() 会直接抛 INTERNAL_ERROR，新用户注册失败。
 *
 * <p>本类在 Spring Boot 启动时（@Order(1) 最早跑）兜底建数据：
 * <ul>
 *   <li>{@code sys_client_role} → 补 USER / VIP 两个角色（id 走 ASSIGN_ID，不强绑 1）</li>
 *   <li>{@code sys_client_permission} → 补 11 个 ai:client-* 权限码（id 固定 513-523）</li>
 *   <li>{@code sys_client_role_permission} → 把 USER 角色绑上这 11 个权限</li>
 * </ul>
 *
 * <p>完全 idempotent（按 code 判存在，跳过已存在项），可重复执行。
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
    // 2. 兜底 11 个 ai:client-* 权限码
    // ============================================================

    /** 11 个权限码定义（id 固定，对齐原 init-80/81 的设计） */
    private record PermDef(long id, String code, String name) {}

    private static final List<PermDef> ALL_PERMS = List.of(
            new PermDef(513, "ai:client-provider:list",   "查询客户端 AI 服务商"),
            new PermDef(514, "ai:client-provider:create", "创建客户端 AI 服务商"),
            new PermDef(515, "ai:client-provider:update", "更新客户端 AI 服务商"),
            new PermDef(516, "ai:client-provider:delete", "删除客户端 AI 服务商"),
            new PermDef(517, "ai:client-provider:toggle", "启用/禁用 AI 服务商"),
            new PermDef(518, "ai:client-provider:test",   "测试客户端 AI 服务商"),
            new PermDef(519, "ai:client-model:list",      "查询客户端 AI 模型"),
            new PermDef(520, "ai:client-model:create",    "创建客户端 AI 模型"),
            new PermDef(521, "ai:client-model:update",    "更新客户端 AI 模型"),
            new PermDef(522, "ai:client-model:delete",    "删除客户端 AI 模型"),
            new PermDef(523, "ai:client-model:toggle",    "启用/禁用 AI 模型")
    );

    private void ensurePermissions() {
        for (PermDef def : ALL_PERMS) {
            if (clientPermissionMapper.selectById(def.id()) != null) {
                continue;
            }
            ClientPermissionDO perm = new ClientPermissionDO();
            perm.setId(def.id());
            perm.setCode(def.code());
            perm.setName(def.name());
            perm.setStatus((short) 1);
            clientPermissionMapper.insert(perm);
            log.info("[ClientDataInitializer] 插入权限: id={}, code={}", def.id(), def.code());
        }
    }

    // ============================================================
    // 3. 兜底 USER 角色 ↔ 11 个权限的绑定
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
            if (existsRolePermission(userRole.getId(), def.id())) {
                continue;
            }
            ClientRolePermissionDO rp = new ClientRolePermissionDO();
            rp.setRoleId(userRole.getId());
            rp.setPermissionId(def.id());
            rp.setStatus((short) 1);
            clientRolePermissionMapper.insert(rp);
            bound++;
        }
        log.info("[ClientDataInitializer] USER 角色新增绑定 {} 条 ai:client-* 权限（累计 11 条）", bound);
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