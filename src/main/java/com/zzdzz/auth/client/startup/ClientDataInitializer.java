package com.zzdzz.auth.client.startup;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.auth.client.persistence.entity.ClientPermissionDO;
import com.zzdzz.auth.client.persistence.entity.ClientRoleDO;
import com.zzdzz.auth.client.persistence.entity.ClientRolePermissionDO;
import com.zzdzz.auth.client.persistence.mapper.ClientPermissionMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientRolePermissionMapper;
import com.zzdzz.auth.shared.aspect.SysPermissionAspect;
import com.zzdzz.auth.shared.persistence.entity.SysPermissionDO;
import com.zzdzz.auth.shared.persistence.entity.SysRoleDO;
import com.zzdzz.auth.shared.persistence.entity.SysRolePermissionDO;
import com.zzdzz.auth.shared.persistence.mapper.SysPermissionMapper;
import com.zzdzz.auth.shared.persistence.mapper.SysRoleMapper;
import com.zzdzz.auth.shared.persistence.mapper.SysRolePermissionMapper;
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
 *   <li>{@code sys_client_permission} → 补 ai:client-* 权限码（id 由 MyBatis-Plus AUTO_INCREMENT 生成，<b>不硬编码</b>）</li>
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

    // [P3-2026-08-16] 共享新表 mapper：SysPermissionAspect 已切到新表 sys_role_permission 做权限校验，
    // 但 migrate-26 §5a/§5b 的复制 SQL 被注释掉、又无编排脚本执行，导致新表空 → client 用户全 403。
    // 这里启动兜底时同步写新表，保证新表数据完整（幂等，按 code 判存在）。
    private final SysRoleMapper sysRoleMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final SysRolePermissionMapper sysRolePermissionMapper;

    // [P3-2026-08-16] 同步新表后必须 reload 内存 Map，否则 SysPermissionAspect 仍读启动期空表 → 403
    private final SysPermissionAspect sysPermissionAspect;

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

    /**
     * [P3-2026-08-16] 全量同步老表 sys_client_role → 新表 sys_role。
     * <p>SysPermissionAspect 已切到新表 sys_role_permission 做权限校验，但 migrate-26 §5a/§5b
     * 的复制 SQL 被注释掉、又无编排脚本执行，新表 role_permission 长期为空 → client 用户登录后全 403。
     * 此处启动兜底把老表角色全量同步到新表（幂等：按 code 判存在）。
     */
    private void syncSharedRoles() {
        List<ClientRoleDO> roles = clientRoleMapper.selectList(
                new LambdaQueryWrapper<ClientRoleDO>().eq(ClientRoleDO::getDeleted, (short) 0));
        for (ClientRoleDO src : roles) {
            ensureSharedRole(src);
        }
        log.info("[ClientDataInitializer] 同步共享角色 sys_role 完成: 共 {} 条老角色", roles.size());
    }

    private void ensureSharedRole(ClientRoleDO src) {
        if (sysRoleMapper.selectByCode(src.getCode()) != null) {
            return;
        }
        SysRoleDO role = new SysRoleDO();
        role.setCode(src.getCode());
        role.setName(src.getName());
        role.setDescription(src.getDescription());
        role.setUserType("CLIENT");
        role.setSortOrder(src.getSortOrder() != null ? src.getSortOrder() : 0);
        role.setStatus(src.getStatus() != null ? src.getStatus() : (short) 1);
        sysRoleMapper.insert(role);
        log.info("[ClientDataInitializer] 插入共享角色 sys_role: id={}, code={}", role.getId(), src.getCode());
    }

    // ============================================================
    // 2. 兜底 ai:client-* 权限码（id 走 AUTO_INCREMENT，不硬编码）
    // ============================================================

    /** 权限码定义：只声明 code+name，id 由 MyBatis-Plus AUTO_INCREMENT 自动生成 */
    private record PermDef(String code, String name) {}

    /**
     * 兜底权限码清单。
     *
     * <p>新增权限码时，只需在此处加一行（按字母序排列）。id 自动生成，避免与 init SQL 已有 id 冲突。
     *
     * <p>当前覆盖范围（与 {@code init-81-client-ai-config-permissions.sql} 对齐，并补齐 2 个 init-81 漏的）：
     * <ul>
     *   <li>ai:provider:*  6 个（list / create / update / delete / toggle / test）</li>
     *   <li>ai:model:*     5 个（list / create / update / delete / toggle）</li>
     * </ul>
     *
     * <p>[P3-2026-08-16] 统一权限码命名：去掉 client- 前缀，与 admin 端共享同一字符串。
     * 历史命名（ai:client-provider:*, ai:client-model:*）请先跑
     * {@code migrate-23-rename-client-ai-permissions.sql} 完成迁移。
     */
    private static final java.util.List<PermDef> ALL_PERMS = java.util.List.of(
            new PermDef("ai:model:create",    "创建 AI 模型"),
            new PermDef("ai:model:delete",    "删除 AI 模型"),
            new PermDef("ai:model:list",      "查询 AI 模型"),
            new PermDef("ai:model:toggle",    "启用/禁用 AI 模型"),
            new PermDef("ai:model:update",    "更新 AI 模型"),
            new PermDef("ai:provider:create", "创建 AI 服务商"),
            new PermDef("ai:provider:delete", "删除 AI 服务商"),
            new PermDef("ai:provider:list",   "查询 AI 服务商"),
            new PermDef("ai:provider:test",   "测试 AI 服务商"),
            new PermDef("ai:provider:toggle", "启用/禁用 AI 服务商"),
            new PermDef("ai:provider:update", "更新 AI 服务商")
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

    /**
     * [P3-2026-08-16] 全量同步老表 sys_client_permission → 新表 sys_permission。
     * <p>code 跨端共享（决策 C）：若 admin 端已有相同 code 则复用（不重复插入，
     * 因 uk_sys_permission_code_active 唯一约束）。校验按 code 匹配，复用不影响通过。
     * 覆盖 ai:* + novel:* 全套权限码（老表数据完整），避免硬编码清单漏项（如 ai:model:test）。
     */
    private void syncSharedPermissions() {
        List<ClientPermissionDO> perms = clientPermissionMapper.selectList(
                new LambdaQueryWrapper<ClientPermissionDO>().eq(ClientPermissionDO::getDeleted, (short) 0));
        for (ClientPermissionDO src : perms) {
            ensureSharedPermission(src);
        }
        log.info("[ClientDataInitializer] 同步共享权限 sys_permission 完成: 共 {} 条老权限", perms.size());
    }

    private void ensureSharedPermission(ClientPermissionDO src) {
        if (sysPermissionMapper.selectByCode(src.getCode()) != null) {
            return;
        }
        SysPermissionDO perm = new SysPermissionDO();
        perm.setCode(src.getCode());
        perm.setName(src.getName());
        perm.setType("CLIENT");
        perm.setDescription("client 端权限（启动兜底同步）");
        perm.setStatus(src.getStatus() != null ? src.getStatus() : (short) 1);
        sysPermissionMapper.insert(perm);
        log.info("[ClientDataInitializer] 插入共享权限 sys_permission: id={}, code={}", perm.getId(), src.getCode());
    }

    // ============================================================
    // 3. 兜底 USER 角色 ↔ ai:* 权限的绑定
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
        log.info("[ClientDataInitializer] USER 角色新增绑定 {} 条 ai:* 权限", bound);
    }

    private boolean existsRolePermission(Long roleId, Long permId) {
        return clientRolePermissionMapper.selectCount(
                new LambdaQueryWrapper<ClientRolePermissionDO>()
                        .eq(ClientRolePermissionDO::getRoleId, roleId)
                        .eq(ClientRolePermissionDO::getPermissionId, permId)
                        .eq(ClientRolePermissionDO::getDeleted, (short) 0)
        ) > 0;
    }

    /**
     * [P3-2026-08-16] 全量同步老表 sys_client_role_permission → 新表 sys_role_permission。
     * <p>这是 SysPermissionAspect 校验权限的唯一数据源（新表），老表绑定对校验无效。
     * 按 code 反查 role_id / permission_id 做映射（与 migrate-26 的 +10000/+100000 偏移约定解耦），
     * 覆盖老表全部绑定（含 novel:* 业务权限），避免硬编码清单漏项。
     */
    private void syncSharedRolePermissionBindings() {
        // 1. 老表 id → code 映射
        Map<Long, String> oldRoleCodeById = new HashMap<>();
        for (ClientRoleDO r : clientRoleMapper.selectList(
                new LambdaQueryWrapper<ClientRoleDO>().eq(ClientRoleDO::getDeleted, (short) 0))) {
            oldRoleCodeById.put(r.getId(), r.getCode());
        }
        Map<Long, String> oldPermCodeById = new HashMap<>();
        for (ClientPermissionDO p : clientPermissionMapper.selectList(
                new LambdaQueryWrapper<ClientPermissionDO>().eq(ClientPermissionDO::getDeleted, (short) 0))) {
            oldPermCodeById.put(p.getId(), p.getCode());
        }
        // 2. 新表 code → id 映射
        Map<String, Long> newRoleIdByCode = new HashMap<>();
        for (SysRoleDO r : sysRoleMapper.selectList(
                new LambdaQueryWrapper<SysRoleDO>().eq(SysRoleDO::getDeleted, (short) 0))) {
            newRoleIdByCode.put(r.getCode(), r.getId());
        }
        Map<String, Long> newPermIdByCode = new HashMap<>();
        for (SysPermissionDO p : sysPermissionMapper.selectList(
                new LambdaQueryWrapper<SysPermissionDO>().eq(SysPermissionDO::getDeleted, (short) 0))) {
            newPermIdByCode.put(p.getCode(), p.getId());
        }
        // 3. 遍历老表绑定，按 code 映射到新表 id 后补绑定
        List<ClientRolePermissionDO> bindings = clientRolePermissionMapper.selectList(
                new LambdaQueryWrapper<ClientRolePermissionDO>().eq(ClientRolePermissionDO::getDeleted, (short) 0));
        int bound = 0;
        for (ClientRolePermissionDO src : bindings) {
            String roleCode = oldRoleCodeById.get(src.getRoleId());
            String permCode = oldPermCodeById.get(src.getPermissionId());
            if (roleCode == null || permCode == null) {
                continue;
            }
            Long newRoleId = newRoleIdByCode.get(roleCode);
            Long newPermId = newPermIdByCode.get(permCode);
            if (newRoleId == null || newPermId == null) {
                log.warn("[ClientDataInitializer] 共享绑定映射失败: role={}, perm={}", roleCode, permCode);
                continue;
            }
            if (existsSharedRolePermission(newRoleId, newPermId)) {
                continue;
            }
            SysRolePermissionDO rp = new SysRolePermissionDO();
            rp.setRoleId(newRoleId);
            rp.setPermissionId(newPermId);
            rp.setStatus((short) 1);
            sysRolePermissionMapper.insert(rp);
            bound++;
        }
        log.info("[ClientDataInitializer] 同步共享绑定 sys_role_permission 完成: 新增 {} 条 / 共 {} 条老绑定",
                bound, bindings.size());
    }

    private boolean existsSharedRolePermission(Long roleId, Long permId) {
        return sysRolePermissionMapper.selectCount(
                new LambdaQueryWrapper<SysRolePermissionDO>()
                        .eq(SysRolePermissionDO::getRoleId, roleId)
                        .eq(SysRolePermissionDO::getPermissionId, permId)
                        .eq(SysRolePermissionDO::getDeleted, (short) 0)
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
        syncSharedRoles();
        syncSharedPermissions();
        syncSharedRolePermissionBindings();
        // 关键：同步新表后必须 reload，否则 SysPermissionAspect 内存 ROLE_PERMISSIONS 仍是启动期空表
        int totalPerms = sysPermissionAspect.reload();
        log.info("[ClientDataInitializer] 已触发 SysPermissionAspect.reload，共 {} 条角色权限", totalPerms);
        log.info("[ClientDataInitializer] 兜底检查完成");
    }
}