package com.zzdzz.auth.admin.service;

import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.auth.admin.api.form.UserFormReq;
import com.zzdzz.auth.admin.api.vo.ResetPasswordResp;
import com.zzdzz.auth.admin.api.vo.RoleVO;
import com.zzdzz.auth.admin.api.vo.UserVO;
import com.zzdzz.auth.admin.persistence.entity.AdminRoleDO;
import com.zzdzz.auth.admin.persistence.entity.AdminUserDO;
import com.zzdzz.auth.admin.persistence.entity.AdminUserRoleDO;
import com.zzdzz.auth.admin.persistence.mapper.AdminRoleMapper;
import com.zzdzz.auth.admin.persistence.mapper.AdminUserMapper;
import com.zzdzz.auth.admin.persistence.mapper.AdminUserRoleMapper;
import com.zzdzz.auth.client.persistence.entity.ClientRoleDO;
import com.zzdzz.auth.client.persistence.entity.ClientUserDO;
import com.zzdzz.auth.client.persistence.entity.ClientUserRoleDO;
import com.zzdzz.auth.client.persistence.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientUserMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientUserRoleMapper;
import com.zzdzz.common.api.vo.PageResp;
import com.zzdzz.auth.shared.service.SharedRefreshTokenService;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import com.zzdzz.common.util.PasswordUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.List;

/**
 * Admin 端用户管理服务：同时管 admin 和 client 两边的用户。
 * <p>
 * 通过 userType 字段路由到 sys_admin_user 或 sys_client_user 表。
 * <p>
 * 公共审计字段（{@code createTime/updateTime/createdBy/updatedBy}）由
 * {@link com.zzdzz.common.persistence.handler.AuditMetaObjectHandler} 自动填充，
 * 本 Service 不再手动 setCreatedAt/setCreatedBy 等。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminUserManageService {

    private final AdminUserMapper adminUserMapper;
    private final AdminUserRoleMapper adminUserRoleMapper;
    private final AdminRoleMapper adminRoleMapper;
    private final ClientUserMapper clientUserMapper;
    private final ClientUserRoleMapper clientUserRoleMapper;
    private final ClientRoleMapper clientRoleMapper;
    private final SharedRefreshTokenService refreshTokenService;
    private final PasswordUtil passwordUtil;

    // ==================== 查询 ====================

    public PageResp<UserVO> listUsers(String userType, String keyword, Integer status, Long current, Long size) {
        return switch (userType) {
            case "ADMIN" -> listAdminUsers(keyword, status, current, size);
            case "CLIENT" -> listClientUsers(keyword, status, current, size);
            default -> throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        };
    }

    private PageResp<UserVO> listAdminUsers(String keyword, Integer status, Long current, Long size) {
        Page<AdminUserDO> page = new Page<>(current, size);
        LambdaQueryWrapper<AdminUserDO> w = new LambdaQueryWrapper<AdminUserDO>()
                .eq(AdminUserDO::getDeleted, 0)
                .orderByDesc(AdminUserDO::getCreateTime);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(AdminUserDO::getUsername, keyword)
                    .or().like(AdminUserDO::getNickname, keyword)
                    .or().like(AdminUserDO::getEmail, keyword));
        }
        if (status != null) w.eq(AdminUserDO::getStatus, status.shortValue());
        Page<AdminUserDO> res = adminUserMapper.selectPage(page, w);
        List<UserVO> records = res.getRecords().stream().map(this::toAdminUserVO).toList();
        return PageResp.<UserVO>builder()
                .records(records)
                .total(res.getTotal())
                .current(res.getCurrent())
                .size(res.getSize())
                .build();
    }

    private PageResp<UserVO> listClientUsers(String keyword, Integer status, Long current, Long size) {
        Page<ClientUserDO> page = new Page<>(current, size);
        LambdaQueryWrapper<ClientUserDO> w = new LambdaQueryWrapper<ClientUserDO>()
                .eq(ClientUserDO::getDeleted, 0)
                .orderByDesc(ClientUserDO::getCreateTime);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(ClientUserDO::getUsername, keyword)
                    .or().like(ClientUserDO::getNickname, keyword)
                    .or().like(ClientUserDO::getEmail, keyword));
        }
        if (status != null) w.eq(ClientUserDO::getStatus, status.shortValue());
        Page<ClientUserDO> res = clientUserMapper.selectPage(page, w);
        List<UserVO> records = res.getRecords().stream().map(this::toClientUserVO).toList();
        return PageResp.<UserVO>builder()
                .records(records)
                .total(res.getTotal())
                .current(res.getCurrent())
                .size(res.getSize())
                .build();
    }

    public UserVO getUser(String userType, Long id) {
        return switch (userType) {
            case "ADMIN" -> toAdminUserVO(loadAdminUser(id));
            case "CLIENT" -> toClientUserVO(loadClientUser(id));
            default -> throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        };
    }

    // ==================== 创建 ====================

    @Transactional
    public Long createUser(UserFormReq req) {
        if (!"ADMIN".equals(req.getUserType()) && !"CLIENT".equals(req.getUserType())) {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
        if (req.getPassword() == null || req.getPassword().isBlank()) {
            throw new BizException(ResultCode.BAD_REQUEST, "创建用户必须提供初始密码");
        }
        String plainPassword = passwordUtil.decryptInput(req.getPassword());

        if ("ADMIN".equals(req.getUserType())) {
            ensureAdminUsernameUnique(req.getUsername(), null);
            AdminUserDO u = new AdminUserDO();
            u.setUsername(req.getUsername());
            u.setPasswordHash(passwordUtil.hash(plainPassword));
            u.setNickname(req.getNickname());
            u.setEmail(req.getEmail());
            u.setPhone(req.getPhone());
            u.setStatus(req.getStatus() == null ? (short) 1 : req.getStatus().shortValue());
            // createdBy/createTime/updateTime/updatedBy 由 MetaObjectHandler 自动填充
            adminUserMapper.insert(u);
            replaceAdminUserRoles(u.getId(), req.getRoleIds());
            log.info("创建 admin 用户: id={}, username={}", u.getId(), u.getUsername());
            return u.getId();
        } else {
            ensureClientUsernameUnique(req.getUsername(), null);
            ClientUserDO u = new ClientUserDO();
            u.setUsername(req.getUsername());
            u.setPasswordHash(passwordUtil.hash(plainPassword));
            u.setNickname(req.getNickname());
            u.setEmail(req.getEmail());
            u.setPhone(req.getPhone());
            u.setStatus(req.getStatus() == null ? (short) 1 : req.getStatus().shortValue());
            clientUserMapper.insert(u);
            replaceClientUserRoles(u.getId(), req.getRoleIds());
            log.info("创建 client 用户: id={}, username={}", u.getId(), u.getUsername());
            return u.getId();
        }
    }

    // ==================== 更新 ====================

    @Transactional
    public void updateUser(String userType, Long id, UserFormReq req) {
        Long currentUserId = com.zzdzz.common.context.UserContext.getUserId();

        if ("ADMIN".equals(userType)) {
            AdminUserDO u = loadAdminUser(id);
            u.setNickname(req.getNickname());
            u.setEmail(req.getEmail());
            u.setPhone(req.getPhone());
            if (req.getStatus() != null) {
                if (id.equals(currentUserId) && req.getStatus() == 0) {
                    throw new BizException(ResultCode.BAD_REQUEST, "不能禁用自己的账号");
                }
                u.setStatus(req.getStatus().shortValue());
            }
            if (req.getPassword() != null && !req.getPassword().isBlank()) {
                u.setPasswordHash(passwordUtil.hash(passwordUtil.decryptInput(req.getPassword())));
                refreshTokenService.revokeAll(id, "ADMIN");
            }
            // updatedBy/updateTime 由 MetaObjectHandler 自动填充
            adminUserMapper.updateById(u);
            if (req.getRoleIds() != null) {
                replaceAdminUserRoles(id, req.getRoleIds());
            }
            log.info("更新 admin 用户: id={}", id);
        } else if ("CLIENT".equals(userType)) {
            ClientUserDO u = loadClientUser(id);
            u.setNickname(req.getNickname());
            u.setEmail(req.getEmail());
            u.setPhone(req.getPhone());
            if (req.getStatus() != null) u.setStatus(req.getStatus().shortValue());
            if (req.getPassword() != null && !req.getPassword().isBlank()) {
                u.setPasswordHash(passwordUtil.hash(passwordUtil.decryptInput(req.getPassword())));
                refreshTokenService.revokeAll(id, "CLIENT");
            }
            clientUserMapper.updateById(u);
            if (req.getRoleIds() != null) {
                replaceClientUserRoles(id, req.getRoleIds());
            }
            log.info("更新 client 用户: id={}", id);
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
    }

    // ==================== 启停 / 重置密码 / 删除 ====================

    public void updateStatus(String userType, Long id, Integer status) {
        Long currentUserId = com.zzdzz.common.context.UserContext.getUserId();
        if ("ADMIN".equals(userType)) {
            if (id.equals(currentUserId) && (status == null || status == 0)) {
                throw new BizException(ResultCode.BAD_REQUEST, "不能禁用自己的账号");
            }
            AdminUserDO u = loadAdminUser(id);
            u.setStatus(status.shortValue());
            adminUserMapper.updateById(u);
        } else if ("CLIENT".equals(userType)) {
            ClientUserDO u = loadClientUser(id);
            u.setStatus(status.shortValue());
            clientUserMapper.updateById(u);
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
    }

    @Transactional
    public ResetPasswordResp resetPassword(String userType, Long id) {
        String newPassword = RandomUtil.randomString(12);
        if ("ADMIN".equals(userType)) {
            AdminUserDO u = loadAdminUser(id);
            u.setPasswordHash(passwordUtil.hash(newPassword));
            adminUserMapper.updateById(u);
            refreshTokenService.revokeAll(id, "ADMIN");
        } else if ("CLIENT".equals(userType)) {
            ClientUserDO u = loadClientUser(id);
            u.setPasswordHash(passwordUtil.hash(newPassword));
            clientUserMapper.updateById(u);
            refreshTokenService.revokeAll(id, "CLIENT");
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
        log.info("重置密码: userType={}, id={}", userType, id);
        return new ResetPasswordResp(newPassword);
    }

    @Transactional
    public void deleteUser(String userType, Long id) {
        Long currentUserId = com.zzdzz.common.context.UserContext.getUserId();
        if ("ADMIN".equals(userType)) {
            if (id.equals(currentUserId)) {
                throw new BizException(ResultCode.BAD_REQUEST, "不能删除自己的账号");
            }
            loadAdminUser(id);  // 校验存在
            // 软删除由 MyBatis-Plus 全局 @TableLogic 自动转换为 UPDATE ... SET deleted=1
            adminUserMapper.deleteById(id);
            refreshTokenService.revokeAll(id, "ADMIN");
        } else if ("CLIENT".equals(userType)) {
            ClientUserDO u = loadClientUser(id);
            // 软删除由 MyBatis-Plus 全局 @TableLogic 自动转换
            clientUserMapper.deleteById(u.getId());
            refreshTokenService.revokeAll(id, "CLIENT");
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
        log.info("删除用户: userType={}, id={}", userType, id);
    }

    // ==================== 角色分配 ====================

    @Transactional
    public void assignRoles(String userType, Long userId, List<Long> roleIds) {
        if ("ADMIN".equals(userType)) {
            loadAdminUser(userId);
            replaceAdminUserRoles(userId, roleIds);
        } else if ("CLIENT".equals(userType)) {
            loadClientUser(userId);
            replaceClientUserRoles(userId, roleIds);
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
    }

    /**
     * 替换 admin 用户的角色关联。注意：MyBatis-Plus 全局逻辑删除开启后，
     * {@code delete(eq(userId))} 会自动转为 {@code UPDATE ... SET deleted=1}，
     * 配合 init-1 §一 {@code uk_sys_admin_user_role_active} partial unique index
     * 保证重复分配 (user_id, role_id) 不冲突。
     */
    private void replaceAdminUserRoles(Long userId, List<Long> roleIds) {
        adminUserRoleMapper.delete(new LambdaQueryWrapper<AdminUserRoleDO>().eq(AdminUserRoleDO::getUserId, userId));
        if (roleIds != null) {
            for (Long rid : roleIds) {
                if (adminRoleMapper.selectById(rid) == null) {
                    throw new BizException(ResultCode.BAD_REQUEST, "admin 角色不存在: " + rid);
                }
                AdminUserRoleDO ur = new AdminUserRoleDO();
                ur.setUserId(userId);
                ur.setRoleId(rid);
                ur.setStatus((short) 1);
                adminUserRoleMapper.insert(ur);
            }
        }
    }

    private void replaceClientUserRoles(Long userId, List<Long> roleIds) {
        clientUserRoleMapper.delete(new LambdaQueryWrapper<ClientUserRoleDO>().eq(ClientUserRoleDO::getUserId, userId));
        if (roleIds != null) {
            for (Long rid : roleIds) {
                if (clientRoleMapper.selectById(rid) == null) {
                    throw new BizException(ResultCode.BAD_REQUEST, "client 角色不存在: " + rid);
                }
                ClientUserRoleDO ur = new ClientUserRoleDO();
                ur.setUserId(userId);
                ur.setRoleId(rid);
                ur.setStatus((short) 1);
                clientUserRoleMapper.insert(ur);
            }
        }
    }

    // ==================== VO 转换 ====================

    private UserVO toAdminUserVO(AdminUserDO u) {
        List<AdminUserRoleDO> urs = adminUserRoleMapper.selectList(
                new LambdaQueryWrapper<AdminUserRoleDO>().eq(AdminUserRoleDO::getUserId, u.getId()));
        List<Long> roleIds = urs.stream().map(AdminUserRoleDO::getRoleId).toList();
        List<String> roleCodes = urs.isEmpty() ? Collections.emptyList()
                : adminRoleMapper.selectByIds(roleIds).stream().map(AdminRoleDO::getCode).toList();
        return UserVO.builder()
                .id(u.getId())
                .userType("ADMIN")
                .username(u.getUsername())
                .nickname(u.getNickname())
                .email(u.getEmail())
                .phone(u.getPhone())
                .status(u.getStatus() == null ? null : u.getStatus().intValue())
                .roles(roleCodes)
                .roleIds(roleIds)
                .lastLoginTime(u.getLastLoginTime())
                .createTime(u.getCreateTime())
                .build();
    }

    private UserVO toClientUserVO(ClientUserDO u) {
        List<ClientUserRoleDO> urs = clientUserRoleMapper.selectList(
                new LambdaQueryWrapper<ClientUserRoleDO>().eq(ClientUserRoleDO::getUserId, u.getId()));
        List<Long> roleIds = urs.stream().map(ClientUserRoleDO::getRoleId).toList();
        List<String> roleCodes = urs.isEmpty() ? Collections.emptyList()
                : clientRoleMapper.selectByIds(roleIds).stream().map(ClientRoleDO::getCode).toList();
        return UserVO.builder()
                .id(u.getId())
                .userType("CLIENT")
                .username(u.getUsername())
                .nickname(u.getNickname())
                .email(u.getEmail())
                .phone(u.getPhone())
                .status(u.getStatus() == null ? null : u.getStatus().intValue())
                .roles(roleCodes)
                .roleIds(roleIds)
                .lastLoginTime(u.getLastLoginTime())
                .createTime(u.getCreateTime())
                .build();
    }

    // ==================== 加载 / 校验 ====================

    private AdminUserDO loadAdminUser(Long id) {
        AdminUserDO u = adminUserMapper.selectById(id);
        if (u == null || u.getDeleted() == 1) {
            throw new BizException(ResultCode.USER_NOT_FOUND);
        }
        return u;
    }

    private ClientUserDO loadClientUser(Long id) {
        ClientUserDO u = clientUserMapper.selectById(id);
        if (u == null || u.getDeleted() == 1) {
            throw new BizException(ResultCode.USER_NOT_FOUND);
        }
        return u;
    }

    private void ensureAdminUsernameUnique(String username, Long excludeId) {
        Long count = adminUserMapper.selectCount(new LambdaQueryWrapper<AdminUserDO>()
                .eq(AdminUserDO::getUsername, username)
                .eq(AdminUserDO::getDeleted, 0)
                .ne(excludeId != null, AdminUserDO::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ResultCode.DATA_ALREADY_EXISTS, "admin 用户名已存在");
        }
    }

    private void ensureClientUsernameUnique(String username, Long excludeId) {
        Long count = clientUserMapper.selectCount(new LambdaQueryWrapper<ClientUserDO>()
                .eq(ClientUserDO::getUsername, username)
                .eq(ClientUserDO::getDeleted, 0)
                .ne(excludeId != null, ClientUserDO::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ResultCode.DATA_ALREADY_EXISTS, "client 用户名已存在");
        }
    }
}