package com.zzdzz.auth.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.auth.admin.dto.PermissionVO;
import com.zzdzz.auth.admin.dto.RoleFormReq;
import com.zzdzz.auth.admin.dto.RoleVO;
import com.zzdzz.auth.admin.entity.AdminPermission;
import com.zzdzz.auth.admin.entity.AdminRole;
import com.zzdzz.auth.admin.entity.AdminRolePermission;
import com.zzdzz.auth.admin.mapper.AdminPermissionMapper;
import com.zzdzz.auth.admin.mapper.AdminRoleMapper;
import com.zzdzz.auth.admin.mapper.AdminRolePermissionMapper;
import com.zzdzz.auth.client.entity.ClientPermission;
import com.zzdzz.auth.client.entity.ClientRole;
import com.zzdzz.auth.client.entity.ClientRolePermission;
import com.zzdzz.auth.client.mapper.ClientPermissionMapper;
import com.zzdzz.auth.client.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.mapper.ClientRolePermissionMapper;
import com.zzdzz.auth.common.dto.PageResp;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * Admin 端角色管理服务：同时管 admin 和 client 两边的角色与权限。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminRoleManageService {

    private final AdminRoleMapper adminRoleMapper;
    private final AdminPermissionMapper adminPermissionMapper;
    private final AdminRolePermissionMapper adminRolePermissionMapper;
    private final ClientRoleMapper clientRoleMapper;
    private final ClientPermissionMapper clientPermissionMapper;
    private final ClientRolePermissionMapper clientRolePermissionMapper;

    // ==================== 角色查询 ====================

    public PageResp<RoleVO> listRoles(String userType, String keyword, Long current, Long size) {
        return switch (userType) {
            case "ADMIN" -> listAdminRoles(keyword, current, size);
            case "CLIENT" -> listClientRoles(keyword, current, size);
            default -> throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        };
    }

    private PageResp<RoleVO> listAdminRoles(String keyword, Long current, Long size) {
        Page<AdminRole> page = new Page<>(current, size);
        LambdaQueryWrapper<AdminRole> w = new LambdaQueryWrapper<AdminRole>()
                .eq(AdminRole::getDeleted, 0)
                .orderByAsc(AdminRole::getSort);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(AdminRole::getCode, keyword).or().like(AdminRole::getName, keyword));
        }
        Page<AdminRole> res = adminRoleMapper.selectPage(page, w);
        List<RoleVO> records = res.getRecords().stream().map(r -> toAdminRoleVO(r, false)).toList();
        return new PageResp<>(records, res.getTotal(), res.getCurrent(), res.getSize());
    }

    private PageResp<RoleVO> listClientRoles(String keyword, Long current, Long size) {
        Page<ClientRole> page = new Page<>(current, size);
        LambdaQueryWrapper<ClientRole> w = new LambdaQueryWrapper<ClientRole>()
                .eq(ClientRole::getDeleted, 0)
                .orderByAsc(ClientRole::getSort);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(ClientRole::getCode, keyword).or().like(ClientRole::getName, keyword));
        }
        Page<ClientRole> res = clientRoleMapper.selectPage(page, w);
        List<RoleVO> records = res.getRecords().stream().map(r -> toClientRoleVO(r, false)).toList();
        return new PageResp<>(records, res.getTotal(), res.getCurrent(), res.getSize());
    }

    public RoleVO getRole(String userType, Long id, boolean withPermissions) {
        return switch (userType) {
            case "ADMIN" -> toAdminRoleVO(loadAdminRole(id), withPermissions);
            case "CLIENT" -> toClientRoleVO(loadClientRole(id), withPermissions);
            default -> throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        };
    }

    // ==================== 角色 CRUD ====================

    @Transactional
    public Long createRole(RoleFormReq req) {
        if (!"ADMIN".equals(req.getUserType()) && !"CLIENT".equals(req.getUserType())) {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }

        if ("ADMIN".equals(req.getUserType())) {
            ensureAdminRoleCodeUnique(req.getCode(), null);
            AdminRole r = new AdminRole();
            r.setCode(req.getCode());
            r.setName(req.getName());
            r.setDescription(req.getDescription());
            r.setSort(req.getSort() == null ? 0 : req.getSort());
            r.setStatus(req.getStatus() == null ? 1 : req.getStatus());
            adminRoleMapper.insert(r);
            replaceAdminRolePermissions(r.getId(), req.getPermissionIds());
            log.info("创建 admin 角色: id={}, code={}", r.getId(), r.getCode());
            return r.getId();
        } else {
            ensureClientRoleCodeUnique(req.getCode(), null);
            ClientRole r = new ClientRole();
            r.setCode(req.getCode());
            r.setName(req.getName());
            r.setDescription(req.getDescription());
            r.setSort(req.getSort() == null ? 0 : req.getSort());
            r.setStatus(req.getStatus() == null ? 1 : req.getStatus());
            clientRoleMapper.insert(r);
            replaceClientRolePermissions(r.getId(), req.getPermissionIds());
            log.info("创建 client 角色: id={}, code={}", r.getId(), r.getCode());
            return r.getId();
        }
    }

    @Transactional
    public void updateRole(String userType, Long id, RoleFormReq req) {
        if ("ADMIN".equals(userType)) {
            AdminRole r = loadAdminRole(id);
            r.setName(req.getName());
            r.setDescription(req.getDescription());
            if (req.getSort() != null) r.setSort(req.getSort());
            if (req.getStatus() != null) r.setStatus(req.getStatus());
            adminRoleMapper.updateById(r);
            if (req.getPermissionIds() != null) {
                replaceAdminRolePermissions(id, req.getPermissionIds());
            }
            log.info("更新 admin 角色: id={}", id);
        } else if ("CLIENT".equals(userType)) {
            ClientRole r = loadClientRole(id);
            r.setName(req.getName());
            r.setDescription(req.getDescription());
            if (req.getSort() != null) r.setSort(req.getSort());
            if (req.getStatus() != null) r.setStatus(req.getStatus());
            clientRoleMapper.updateById(r);
            if (req.getPermissionIds() != null) {
                replaceClientRolePermissions(id, req.getPermissionIds());
            }
            log.info("更新 client 角色: id={}", id);
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
    }

    @Transactional
    public void deleteRole(String userType, Long id) {
        if ("ADMIN".equals(userType)) {
            AdminRole r = loadAdminRole(id);
            r.setDeleted(1);
            adminRoleMapper.updateById(r);
            adminRolePermissionMapper.delete(
                    new LambdaQueryWrapper<AdminRolePermission>().eq(AdminRolePermission::getRoleId, id));
        } else if ("CLIENT".equals(userType)) {
            ClientRole r = loadClientRole(id);
            r.setDeleted(1);
            clientRoleMapper.updateById(r);
            clientRolePermissionMapper.delete(
                    new LambdaQueryWrapper<ClientRolePermission>().eq(ClientRolePermission::getRoleId, id));
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
        log.info("删除角色: userType={}, id={}", userType, id);
    }

    // ==================== 权限分配 ====================

    @Transactional
    public void assignPermissions(String userType, Long roleId, List<Long> permissionIds) {
        if ("ADMIN".equals(userType)) {
            loadAdminRole(roleId);
            replaceAdminRolePermissions(roleId, permissionIds);
        } else if ("CLIENT".equals(userType)) {
            loadClientRole(roleId);
            replaceClientRolePermissions(roleId, permissionIds);
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
        log.info("分配权限: userType={}, roleId={}, count={}", userType, roleId,
                permissionIds == null ? 0 : permissionIds.size());
    }

    // ==================== 权限查询 ====================

    public List<PermissionVO> listPermissions(String userType) {
        if ("ADMIN".equals(userType)) {
            return adminPermissionMapper.selectList(
                    new LambdaQueryWrapper<AdminPermission>()
                            .eq(AdminPermission::getDeleted, 0)
                            .orderByAsc(AdminPermission::getId))
                    .stream().map(this::toAdminPermissionVO).toList();
        } else if ("CLIENT".equals(userType)) {
            return clientPermissionMapper.selectList(
                    new LambdaQueryWrapper<ClientPermission>()
                            .eq(ClientPermission::getDeleted, 0)
                            .orderByAsc(ClientPermission::getId))
                    .stream().map(this::toClientPermissionVO).toList();
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
    }

    // ==================== 私有方法 ====================

    private void replaceAdminRolePermissions(Long roleId, List<Long> permissionIds) {
        adminRolePermissionMapper.delete(
                new LambdaQueryWrapper<AdminRolePermission>().eq(AdminRolePermission::getRoleId, roleId));
        if (permissionIds != null) {
            for (Long pid : permissionIds) {
                if (adminPermissionMapper.selectById(pid) == null) {
                    throw new BizException(ResultCode.BAD_REQUEST, "admin 权限不存在: " + pid);
                }
                AdminRolePermission rp = new AdminRolePermission();
                rp.setRoleId(roleId);
                rp.setPermissionId(pid);
                rp.setCreatedAt(LocalDateTime.now());
                adminRolePermissionMapper.insert(rp);
            }
        }
    }

    private void replaceClientRolePermissions(Long roleId, List<Long> permissionIds) {
        clientRolePermissionMapper.delete(
                new LambdaQueryWrapper<ClientRolePermission>().eq(ClientRolePermission::getRoleId, roleId));
        if (permissionIds != null) {
            for (Long pid : permissionIds) {
                if (clientPermissionMapper.selectById(pid) == null) {
                    throw new BizException(ResultCode.BAD_REQUEST, "client 权限不存在: " + pid);
                }
                ClientRolePermission rp = new ClientRolePermission();
                rp.setRoleId(roleId);
                rp.setPermissionId(pid);
                rp.setCreatedAt(LocalDateTime.now());
                clientRolePermissionMapper.insert(rp);
            }
        }
    }

    private AdminRole loadAdminRole(Long id) {
        AdminRole r = adminRoleMapper.selectById(id);
        if (r == null || r.getDeleted() == 1) {
            throw new BizException(ResultCode.DATA_NOT_FOUND, "admin 角色不存在");
        }
        return r;
    }

    private ClientRole loadClientRole(Long id) {
        ClientRole r = clientRoleMapper.selectById(id);
        if (r == null || r.getDeleted() == 1) {
            throw new BizException(ResultCode.DATA_NOT_FOUND, "client 角色不存在");
        }
        return r;
    }

    private void ensureAdminRoleCodeUnique(String code, Long excludeId) {
        Long count = adminRoleMapper.selectCount(new LambdaQueryWrapper<AdminRole>()
                .eq(AdminRole::getCode, code)
                .eq(AdminRole::getDeleted, 0)
                .ne(excludeId != null, AdminRole::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ResultCode.DATA_ALREADY_EXISTS, "admin 角色 code 已存在");
        }
    }

    private void ensureClientRoleCodeUnique(String code, Long excludeId) {
        Long count = clientRoleMapper.selectCount(new LambdaQueryWrapper<ClientRole>()
                .eq(ClientRole::getCode, code)
                .eq(ClientRole::getDeleted, 0)
                .ne(excludeId != null, ClientRole::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ResultCode.DATA_ALREADY_EXISTS, "client 角色 code 已存在");
        }
    }

    private RoleVO toAdminRoleVO(AdminRole r, boolean withPermissions) {
        List<AdminRolePermission> rps = adminRolePermissionMapper.selectList(
                new LambdaQueryWrapper<AdminRolePermission>().eq(AdminRolePermission::getRoleId, r.getId()));
        List<Long> permissionIds = rps.stream().map(AdminRolePermission::getPermissionId).toList();
        List<PermissionVO> details = Collections.emptyList();
        if (withPermissions && !permissionIds.isEmpty()) {
            details = adminPermissionMapper.selectBatchIds(permissionIds).stream()
                    .map(this::toAdminPermissionVO).toList();
        }
        return RoleVO.builder()
                .id(r.getId())
                .userType("ADMIN")
                .code(r.getCode())
                .name(r.getName())
                .description(r.getDescription())
                .sort(r.getSort())
                .status(r.getStatus())
                .permissionIds(permissionIds)
                .permissionDetails(details)
                .createdAt(r.getCreatedAt())
                .build();
    }

    private RoleVO toClientRoleVO(ClientRole r, boolean withPermissions) {
        List<ClientRolePermission> rps = clientRolePermissionMapper.selectList(
                new LambdaQueryWrapper<ClientRolePermission>().eq(ClientRolePermission::getRoleId, r.getId()));
        List<Long> permissionIds = rps.stream().map(ClientRolePermission::getPermissionId).toList();
        List<PermissionVO> details = Collections.emptyList();
        if (withPermissions && !permissionIds.isEmpty()) {
            details = clientPermissionMapper.selectBatchIds(permissionIds).stream()
                    .map(this::toClientPermissionVO).toList();
        }
        return RoleVO.builder()
                .id(r.getId())
                .userType("CLIENT")
                .code(r.getCode())
                .name(r.getName())
                .description(r.getDescription())
                .sort(r.getSort())
                .status(r.getStatus())
                .permissionIds(permissionIds)
                .permissionDetails(details)
                .createdAt(r.getCreatedAt())
                .build();
    }

    private PermissionVO toAdminPermissionVO(AdminPermission p) {
        return PermissionVO.builder()
                .id(p.getId()).userType("ADMIN")
                .code(p.getCode()).name(p.getName()).status(p.getStatus()).build();
    }

    private PermissionVO toClientPermissionVO(ClientPermission p) {
        return PermissionVO.builder()
                .id(p.getId()).userType("CLIENT")
                .code(p.getCode()).name(p.getName()).status(p.getStatus()).build();
    }
}
