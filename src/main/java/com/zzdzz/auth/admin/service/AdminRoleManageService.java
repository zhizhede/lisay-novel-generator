package com.zzdzz.auth.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.auth.admin.api.form.RoleFormReq;
import com.zzdzz.auth.admin.api.vo.PermissionVO;
import com.zzdzz.auth.admin.api.vo.RoleVO;
import com.zzdzz.auth.admin.persistence.entity.AdminPermissionDO;
import com.zzdzz.auth.admin.persistence.entity.AdminRoleDO;
import com.zzdzz.auth.admin.persistence.entity.AdminRolePermissionDO;
import com.zzdzz.auth.admin.persistence.mapper.AdminPermissionMapper;
import com.zzdzz.auth.admin.persistence.mapper.AdminRoleMapper;
import com.zzdzz.auth.admin.persistence.mapper.AdminRolePermissionMapper;
import com.zzdzz.auth.client.persistence.entity.ClientPermissionDO;
import com.zzdzz.auth.client.persistence.entity.ClientRoleDO;
import com.zzdzz.auth.client.persistence.entity.ClientRolePermissionDO;
import com.zzdzz.auth.client.persistence.mapper.ClientPermissionMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientRolePermissionMapper;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;

/**
 * Admin 端角色管理服务：同时管 admin 和 client 两边的角色与权限。
 * <p>
 * 中间表继承 BaseAuditEntity 后，{@code delete(eq(roleId))} 自动转软删除
 * （详见 init-1 partial unique index {@code uk_sys_*_active}）。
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
        Page<AdminRoleDO> page = new Page<>(current, size);
        LambdaQueryWrapper<AdminRoleDO> w = new LambdaQueryWrapper<AdminRoleDO>()
                .eq(AdminRoleDO::getDeleted, 0)
                .orderByAsc(AdminRoleDO::getSortOrder);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(AdminRoleDO::getCode, keyword).or().like(AdminRoleDO::getName, keyword));
        }
        Page<AdminRoleDO> res = adminRoleMapper.selectPage(page, w);
        List<RoleVO> records = res.getRecords().stream().map(r -> toAdminRoleVO(r, false)).toList();
        return PageResp.<RoleVO>builder()
                .records(records)
                .total(res.getTotal())
                .current(res.getCurrent())
                .size(res.getSize())
                .build();
    }

    private PageResp<RoleVO> listClientRoles(String keyword, Long current, Long size) {
        Page<ClientRoleDO> page = new Page<>(current, size);
        LambdaQueryWrapper<ClientRoleDO> w = new LambdaQueryWrapper<ClientRoleDO>()
                .eq(ClientRoleDO::getDeleted, 0)
                .orderByAsc(ClientRoleDO::getSortOrder);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(ClientRoleDO::getCode, keyword).or().like(ClientRoleDO::getName, keyword));
        }
        Page<ClientRoleDO> res = clientRoleMapper.selectPage(page, w);
        List<RoleVO> records = res.getRecords().stream().map(r -> toClientRoleVO(r, false)).toList();
        return PageResp.<RoleVO>builder()
                .records(records)
                .total(res.getTotal())
                .current(res.getCurrent())
                .size(res.getSize())
                .build();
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
            AdminRoleDO r = new AdminRoleDO();
            r.setCode(req.getCode());
            r.setName(req.getName());
            r.setDescription(req.getDescription());
            r.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
            r.setStatus(req.getStatus() == null ? (short) 1 : req.getStatus().shortValue());
            // 公共字段由 MetaObjectHandler 自动填充
            adminRoleMapper.insert(r);
            replaceAdminRolePermissions(r.getId(), req.getPermissionIds());
            log.info("创建 admin 角色: id={}, code={}", r.getId(), r.getCode());
            return r.getId();
        } else {
            ensureClientRoleCodeUnique(req.getCode(), null);
            ClientRoleDO r = new ClientRoleDO();
            r.setCode(req.getCode());
            r.setName(req.getName());
            r.setDescription(req.getDescription());
            r.setSortOrder(req.getSortOrder() == null ? 0 : req.getSortOrder());
            r.setStatus(req.getStatus() == null ? (short) 1 : req.getStatus().shortValue());
            clientRoleMapper.insert(r);
            replaceClientRolePermissions(r.getId(), req.getPermissionIds());
            log.info("创建 client 角色: id={}, code={}", r.getId(), r.getCode());
            return r.getId();
        }
    }

    @Transactional
    public void updateRole(String userType, Long id, RoleFormReq req) {
        if ("ADMIN".equals(userType)) {
            AdminRoleDO r = loadAdminRole(id);
            r.setName(req.getName());
            r.setDescription(req.getDescription());
            if (req.getSortOrder() != null) r.setSortOrder(req.getSortOrder());
            if (req.getStatus() != null) r.setStatus(req.getStatus().shortValue());
            // updatedBy/updateTime 由 MetaObjectHandler 自动填充
            adminRoleMapper.updateById(r);
            if (req.getPermissionIds() != null) {
                replaceAdminRolePermissions(id, req.getPermissionIds());
            }
            log.info("更新 admin 角色: id={}", id);
        } else if ("CLIENT".equals(userType)) {
            ClientRoleDO r = loadClientRole(id);
            r.setName(req.getName());
            r.setDescription(req.getDescription());
            if (req.getSortOrder() != null) r.setSortOrder(req.getSortOrder());
            if (req.getStatus() != null) r.setStatus(req.getStatus().shortValue());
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
            AdminRoleDO r = loadAdminRole(id);
            // 软删除由 MyBatis-Plus 全局 @TableLogic 自动转换
            adminRoleMapper.deleteById(r.getId());
            // 中间表软删除（MyBatis-Plus 全局 @TableLogic 自动转换）
            adminRolePermissionMapper.delete(
                    new LambdaQueryWrapper<AdminRolePermissionDO>().eq(AdminRolePermissionDO::getRoleId, id));
        } else if ("CLIENT".equals(userType)) {
            ClientRoleDO r = loadClientRole(id);
            clientRoleMapper.deleteById(r.getId());
            clientRolePermissionMapper.delete(
                    new LambdaQueryWrapper<ClientRolePermissionDO>().eq(ClientRolePermissionDO::getRoleId, id));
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
                    new LambdaQueryWrapper<AdminPermissionDO>()
                            .eq(AdminPermissionDO::getDeleted, 0)
                            .orderByAsc(AdminPermissionDO::getId))
                    .stream().map(this::toAdminPermissionVO).toList();
        } else if ("CLIENT".equals(userType)) {
            return clientPermissionMapper.selectList(
                    new LambdaQueryWrapper<ClientPermissionDO>()
                            .eq(ClientPermissionDO::getDeleted, 0)
                            .orderByAsc(ClientPermissionDO::getId))
                    .stream().map(this::toClientPermissionVO).toList();
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
    }

    // ==================== 私有方法 ====================

    private void replaceAdminRolePermissions(Long roleId, List<Long> permissionIds) {
        adminRolePermissionMapper.delete(
                new LambdaQueryWrapper<AdminRolePermissionDO>().eq(AdminRolePermissionDO::getRoleId, roleId));
        if (permissionIds != null) {
            for (Long pid : permissionIds) {
                if (adminPermissionMapper.selectById(pid) == null) {
                    throw new BizException(ResultCode.BAD_REQUEST, "admin 权限不存在: " + pid);
                }
                AdminRolePermissionDO rp = new AdminRolePermissionDO();
                rp.setRoleId(roleId);
                rp.setPermissionId(pid);
                rp.setStatus((short) 1);
                adminRolePermissionMapper.insert(rp);
            }
        }
    }

    private void replaceClientRolePermissions(Long roleId, List<Long> permissionIds) {
        clientRolePermissionMapper.delete(
                new LambdaQueryWrapper<ClientRolePermissionDO>().eq(ClientRolePermissionDO::getRoleId, roleId));
        if (permissionIds != null) {
            for (Long pid : permissionIds) {
                if (clientPermissionMapper.selectById(pid) == null) {
                    throw new BizException(ResultCode.BAD_REQUEST, "client 权限不存在: " + pid);
                }
                ClientRolePermissionDO rp = new ClientRolePermissionDO();
                rp.setRoleId(roleId);
                rp.setPermissionId(pid);
                rp.setStatus((short) 1);
                clientRolePermissionMapper.insert(rp);
            }
        }
    }

    private AdminRoleDO loadAdminRole(Long id) {
        AdminRoleDO r = adminRoleMapper.selectById(id);
        if (r == null || r.getDeleted() == 1) {
            throw new BizException(ResultCode.DATA_NOT_FOUND, "admin 角色不存在");
        }
        return r;
    }

    private ClientRoleDO loadClientRole(Long id) {
        ClientRoleDO r = clientRoleMapper.selectById(id);
        if (r == null || r.getDeleted() == 1) {
            throw new BizException(ResultCode.DATA_NOT_FOUND, "client 角色不存在");
        }
        return r;
    }

    private void ensureAdminRoleCodeUnique(String code, Long excludeId) {
        Long count = adminRoleMapper.selectCount(new LambdaQueryWrapper<AdminRoleDO>()
                .eq(AdminRoleDO::getCode, code)
                .eq(AdminRoleDO::getDeleted, 0)
                .ne(excludeId != null, AdminRoleDO::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ResultCode.DATA_ALREADY_EXISTS, "admin 角色 code 已存在");
        }
    }

    private void ensureClientRoleCodeUnique(String code, Long excludeId) {
        Long count = clientRoleMapper.selectCount(new LambdaQueryWrapper<ClientRoleDO>()
                .eq(ClientRoleDO::getCode, code)
                .eq(ClientRoleDO::getDeleted, 0)
                .ne(excludeId != null, ClientRoleDO::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ResultCode.DATA_ALREADY_EXISTS, "client 角色 code 已存在");
        }
    }

    private RoleVO toAdminRoleVO(AdminRoleDO r, boolean withPermissions) {
        List<AdminRolePermissionDO> rps = adminRolePermissionMapper.selectList(
                new LambdaQueryWrapper<AdminRolePermissionDO>().eq(AdminRolePermissionDO::getRoleId, r.getId()));
        List<Long> permissionIds = rps.stream().map(AdminRolePermissionDO::getPermissionId).toList();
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
                .sortOrder(r.getSortOrder())
                .status(r.getStatus() == null ? null : r.getStatus().intValue())
                .permissionIds(permissionIds)
                .permissionDetails(details)
                .createTime(r.getCreateTime())
                .build();
    }

    private RoleVO toClientRoleVO(ClientRoleDO r, boolean withPermissions) {
        List<ClientRolePermissionDO> rps = clientRolePermissionMapper.selectList(
                new LambdaQueryWrapper<ClientRolePermissionDO>().eq(ClientRolePermissionDO::getRoleId, r.getId()));
        List<Long> permissionIds = rps.stream().map(ClientRolePermissionDO::getPermissionId).toList();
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
                .sortOrder(r.getSortOrder())
                .status(r.getStatus() == null ? null : r.getStatus().intValue())
                .permissionIds(permissionIds)
                .permissionDetails(details)
                .createTime(r.getCreateTime())
                .build();
    }

    private PermissionVO toAdminPermissionVO(AdminPermissionDO p) {
        return PermissionVO.builder()
                .id(p.getId())
                .userType("ADMIN")
                .code(p.getCode())
                .name(p.getName())
                .status(p.getStatus() == null ? null : p.getStatus().intValue())
                .build();
    }

    private PermissionVO toClientPermissionVO(ClientPermissionDO p) {
        return PermissionVO.builder()
                .id(p.getId())
                .userType("CLIENT")
                .code(p.getCode())
                .name(p.getName())
                .status(p.getStatus() == null ? null : p.getStatus().intValue())
                .build();
    }
}