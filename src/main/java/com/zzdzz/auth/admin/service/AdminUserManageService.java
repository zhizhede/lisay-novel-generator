package com.zzdzz.auth.admin.service;

import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zzdzz.auth.admin.dto.ResetPasswordResp;
import com.zzdzz.auth.admin.dto.RoleVO;
import com.zzdzz.auth.admin.dto.UserFormReq;
import com.zzdzz.auth.admin.dto.UserVO;
import com.zzdzz.auth.admin.entity.AdminRole;
import com.zzdzz.auth.admin.entity.AdminUser;
import com.zzdzz.auth.admin.entity.AdminUserRole;
import com.zzdzz.auth.admin.mapper.AdminRoleMapper;
import com.zzdzz.auth.admin.mapper.AdminUserMapper;
import com.zzdzz.auth.admin.mapper.AdminUserRoleMapper;
import com.zzdzz.auth.client.entity.ClientRole;
import com.zzdzz.auth.client.entity.ClientUser;
import com.zzdzz.auth.client.entity.ClientUserRole;
import com.zzdzz.auth.client.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.mapper.ClientUserMapper;
import com.zzdzz.auth.client.mapper.ClientUserRoleMapper;
import com.zzdzz.auth.common.dto.PageResp;
import com.zzdzz.auth.shared.service.SharedRefreshTokenService;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import com.zzdzz.common.util.PasswordUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * Admin 端用户管理服务：同时管 admin 和 client 两边的用户。
 * <p>
 * 通过 userType 字段路由到 sys_admin_user 或 sys_client_user 表。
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
        Page<AdminUser> page = new Page<>(current, size);
        LambdaQueryWrapper<AdminUser> w = new LambdaQueryWrapper<AdminUser>()
                .eq(AdminUser::getDeleted, 0)
                .orderByDesc(AdminUser::getCreatedAt);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(AdminUser::getUsername, keyword)
                    .or().like(AdminUser::getNickname, keyword)
                    .or().like(AdminUser::getEmail, keyword));
        }
        if (status != null) w.eq(AdminUser::getStatus, status);
        Page<AdminUser> res = adminUserMapper.selectPage(page, w);
        List<UserVO> records = res.getRecords().stream().map(u -> toAdminUserVO(u)).toList();
        return new PageResp<>(records, res.getTotal(), res.getCurrent(), res.getSize());
    }

    private PageResp<UserVO> listClientUsers(String keyword, Integer status, Long current, Long size) {
        Page<ClientUser> page = new Page<>(current, size);
        LambdaQueryWrapper<ClientUser> w = new LambdaQueryWrapper<ClientUser>()
                .eq(ClientUser::getDeleted, 0)
                .orderByDesc(ClientUser::getCreatedAt);
        if (keyword != null && !keyword.isBlank()) {
            w.and(q -> q.like(ClientUser::getUsername, keyword)
                    .or().like(ClientUser::getNickname, keyword)
                    .or().like(ClientUser::getEmail, keyword));
        }
        if (status != null) w.eq(ClientUser::getStatus, status);
        Page<ClientUser> res = clientUserMapper.selectPage(page, w);
        List<UserVO> records = res.getRecords().stream().map(this::toClientUserVO).toList();
        return new PageResp<>(records, res.getTotal(), res.getCurrent(), res.getSize());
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
        Long currentUserId = UserContext.getUserId();

        if ("ADMIN".equals(req.getUserType())) {
            ensureAdminUsernameUnique(req.getUsername(), null);
            AdminUser u = new AdminUser();
            u.setUsername(req.getUsername());
            u.setPassword(passwordUtil.hash(req.getPassword()));
            u.setNickname(req.getNickname());
            u.setEmail(req.getEmail());
            u.setPhone(req.getPhone());
            u.setStatus(req.getStatus() == null ? 1 : req.getStatus());
            u.setCreatedBy(currentUserId);
            adminUserMapper.insert(u);
            replaceAdminUserRoles(u.getId(), req.getRoleIds());
            log.info("创建 admin 用户: id={}, username={}", u.getId(), u.getUsername());
            return u.getId();
        } else {
            ensureClientUsernameUnique(req.getUsername(), null);
            ClientUser u = new ClientUser();
            u.setUsername(req.getUsername());
            u.setPassword(passwordUtil.hash(req.getPassword()));
            u.setNickname(req.getNickname());
            u.setEmail(req.getEmail());
            u.setPhone(req.getPhone());
            u.setStatus(req.getStatus() == null ? 1 : req.getStatus());
            u.setCreatedBy(currentUserId);
            clientUserMapper.insert(u);
            replaceClientUserRoles(u.getId(), req.getRoleIds());
            log.info("创建 client 用户: id={}, username={}", u.getId(), u.getUsername());
            return u.getId();
        }
    }

    // ==================== 更新 ====================

    @Transactional
    public void updateUser(String userType, Long id, UserFormReq req) {
        Long currentUserId = UserContext.getUserId();

        if ("ADMIN".equals(userType)) {
            AdminUser u = loadAdminUser(id);
            u.setNickname(req.getNickname());
            u.setEmail(req.getEmail());
            u.setPhone(req.getPhone());
            if (req.getStatus() != null) {
                if (id.equals(currentUserId) && req.getStatus() == 0) {
                    throw new BizException(ResultCode.BAD_REQUEST, "不能禁用自己的账号");
                }
                u.setStatus(req.getStatus());
            }
            if (req.getPassword() != null && !req.getPassword().isBlank()) {
                u.setPassword(passwordUtil.hash(req.getPassword()));
                // 密码改了，让用户重新登录
                refreshTokenService.revokeAll(id, "ADMIN");
            }
            u.setUpdatedBy(currentUserId);
            adminUserMapper.updateById(u);
            if (req.getRoleIds() != null) {
                replaceAdminUserRoles(id, req.getRoleIds());
            }
            log.info("更新 admin 用户: id={}", id);
        } else if ("CLIENT".equals(userType)) {
            ClientUser u = loadClientUser(id);
            u.setNickname(req.getNickname());
            u.setEmail(req.getEmail());
            u.setPhone(req.getPhone());
            if (req.getStatus() != null) u.setStatus(req.getStatus());
            if (req.getPassword() != null && !req.getPassword().isBlank()) {
                u.setPassword(passwordUtil.hash(req.getPassword()));
                refreshTokenService.revokeAll(id, "CLIENT");
            }
            u.setUpdatedBy(currentUserId);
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
        Long currentUserId = UserContext.getUserId();
        if ("ADMIN".equals(userType)) {
            if (id.equals(currentUserId) && (status == null || status == 0)) {
                throw new BizException(ResultCode.BAD_REQUEST, "不能禁用自己的账号");
            }
            AdminUser u = loadAdminUser(id);
            u.setStatus(status);
            adminUserMapper.updateById(u);
        } else if ("CLIENT".equals(userType)) {
            ClientUser u = loadClientUser(id);
            u.setStatus(status);
            clientUserMapper.updateById(u);
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
    }

    @Transactional
    public ResetPasswordResp resetPassword(String userType, Long id) {
        String newPassword = RandomUtil.randomString(12);
        if ("ADMIN".equals(userType)) {
            AdminUser u = loadAdminUser(id);
            u.setPassword(passwordUtil.hash(newPassword));
            adminUserMapper.updateById(u);
            refreshTokenService.revokeAll(id, "ADMIN");
        } else if ("CLIENT".equals(userType)) {
            ClientUser u = loadClientUser(id);
            u.setPassword(passwordUtil.hash(newPassword));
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
        Long currentUserId = UserContext.getUserId();
        if ("ADMIN".equals(userType)) {
            if (id.equals(currentUserId)) {
                throw new BizException(ResultCode.BAD_REQUEST, "不能删除自己的账号");
            }
            AdminUser u = loadAdminUser(id);
            u.setDeleted(1);
            adminUserMapper.updateById(u);
            refreshTokenService.revokeAll(id, "ADMIN");
        } else if ("CLIENT".equals(userType)) {
            ClientUser u = loadClientUser(id);
            u.setDeleted(1);
            clientUserMapper.updateById(u);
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
            loadAdminUser(userId); // 校验存在
            replaceAdminUserRoles(userId, roleIds);
        } else if ("CLIENT".equals(userType)) {
            loadClientUser(userId);
            replaceClientUserRoles(userId, roleIds);
        } else {
            throw new BizException(ResultCode.BAD_REQUEST, "userType 必须是 ADMIN 或 CLIENT");
        }
    }

    private void replaceAdminUserRoles(Long userId, List<Long> roleIds) {
        adminUserRoleMapper.delete(new LambdaQueryWrapper<AdminUserRole>().eq(AdminUserRole::getUserId, userId));
        if (roleIds != null) {
            for (Long rid : roleIds) {
                // 校验角色存在
                if (adminRoleMapper.selectById(rid) == null) {
                    throw new BizException(ResultCode.BAD_REQUEST, "admin 角色不存在: " + rid);
                }
                AdminUserRole ur = new AdminUserRole();
                ur.setUserId(userId);
                ur.setRoleId(rid);
                ur.setCreatedAt(LocalDateTime.now());
                adminUserRoleMapper.insert(ur);
            }
        }
    }

    private void replaceClientUserRoles(Long userId, List<Long> roleIds) {
        clientUserRoleMapper.delete(new LambdaQueryWrapper<ClientUserRole>().eq(ClientUserRole::getUserId, userId));
        if (roleIds != null) {
            for (Long rid : roleIds) {
                if (clientRoleMapper.selectById(rid) == null) {
                    throw new BizException(ResultCode.BAD_REQUEST, "client 角色不存在: " + rid);
                }
                ClientUserRole ur = new ClientUserRole();
                ur.setUserId(userId);
                ur.setRoleId(rid);
                ur.setCreatedAt(LocalDateTime.now());
                clientUserRoleMapper.insert(ur);
            }
        }
    }

    // ==================== VO 转换 ====================

    private UserVO toAdminUserVO(AdminUser u) {
        List<AdminUserRole> urs = adminUserRoleMapper.selectList(
                new LambdaQueryWrapper<AdminUserRole>().eq(AdminUserRole::getUserId, u.getId()));
        List<Long> roleIds = urs.stream().map(AdminUserRole::getRoleId).toList();
        List<String> roleCodes = urs.isEmpty() ? Collections.emptyList()
                : adminRoleMapper.selectBatchIds(roleIds).stream().map(AdminRole::getCode).toList();
        return UserVO.builder()
                .id(u.getId())
                .userType("ADMIN")
                .username(u.getUsername())
                .nickname(u.getNickname())
                .email(u.getEmail())
                .phone(u.getPhone())
                .status(u.getStatus())
                .roles(roleCodes)
                .roleIds(roleIds)
                .lastLoginTime(u.getLastLoginTime())
                .createdAt(u.getCreatedAt())
                .build();
    }

    private UserVO toClientUserVO(ClientUser u) {
        List<ClientUserRole> urs = clientUserRoleMapper.selectList(
                new LambdaQueryWrapper<ClientUserRole>().eq(ClientUserRole::getUserId, u.getId()));
        List<Long> roleIds = urs.stream().map(ClientUserRole::getRoleId).toList();
        List<String> roleCodes = urs.isEmpty() ? Collections.emptyList()
                : clientRoleMapper.selectBatchIds(roleIds).stream().map(ClientRole::getCode).toList();
        return UserVO.builder()
                .id(u.getId())
                .userType("CLIENT")
                .username(u.getUsername())
                .nickname(u.getNickname())
                .email(u.getEmail())
                .phone(u.getPhone())
                .status(u.getStatus())
                .roles(roleCodes)
                .roleIds(roleIds)
                .lastLoginTime(u.getLastLoginTime())
                .createdAt(u.getCreatedAt())
                .build();
    }

    // ==================== 加载 / 校验 ====================

    private AdminUser loadAdminUser(Long id) {
        AdminUser u = adminUserMapper.selectById(id);
        if (u == null || u.getDeleted() == 1) {
            throw new BizException(ResultCode.USER_NOT_FOUND);
        }
        return u;
    }

    private ClientUser loadClientUser(Long id) {
        ClientUser u = clientUserMapper.selectById(id);
        if (u == null || u.getDeleted() == 1) {
            throw new BizException(ResultCode.USER_NOT_FOUND);
        }
        return u;
    }

    private void ensureAdminUsernameUnique(String username, Long excludeId) {
        Long count = adminUserMapper.selectCount(new LambdaQueryWrapper<AdminUser>()
                .eq(AdminUser::getUsername, username)
                .eq(AdminUser::getDeleted, 0)
                .ne(excludeId != null, AdminUser::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ResultCode.DATA_ALREADY_EXISTS, "admin 用户名已存在");
        }
    }

    private void ensureClientUsernameUnique(String username, Long excludeId) {
        Long count = clientUserMapper.selectCount(new LambdaQueryWrapper<ClientUser>()
                .eq(ClientUser::getUsername, username)
                .eq(ClientUser::getDeleted, 0)
                .ne(excludeId != null, ClientUser::getId, excludeId));
        if (count != null && count > 0) {
            throw new BizException(ResultCode.DATA_ALREADY_EXISTS, "client 用户名已存在");
        }
    }
}
