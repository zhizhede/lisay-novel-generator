package com.zzdzz.auth.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.auth.admin.dto.AdminLoginResp;
import com.zzdzz.auth.admin.entity.AdminRole;
import com.zzdzz.auth.admin.entity.AdminUser;
import com.zzdzz.auth.admin.entity.AdminUserRole;
import com.zzdzz.auth.admin.mapper.AdminRoleMapper;
import com.zzdzz.auth.admin.mapper.AdminUserMapper;
import com.zzdzz.auth.admin.mapper.AdminUserRoleMapper;
import com.zzdzz.auth.shared.service.SharedRefreshTokenService;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.jwt.JwtUtil;
import com.zzdzz.common.result.ResultCode;
import com.zzdzz.common.util.PasswordUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

/**
 * Admin 端登录服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuthService {

    private final AdminUserMapper adminUserMapper;
    private final AdminUserRoleMapper adminUserRoleMapper;
    private final AdminRoleMapper adminRoleMapper;
    private final JwtUtil jwtUtil;
    private final SharedRefreshTokenService refreshTokenService;
    private final PasswordUtil passwordUtil;

    public AdminLoginResp login(String username, String password, String device, String ip) {
        AdminUser user = adminUserMapper.selectOne(
                new LambdaQueryWrapper<AdminUser>()
                        .eq(AdminUser::getUsername, username)
                        .eq(AdminUser::getDeleted, 0));

        // 加密开关：true → RSA 解密；false → 原样
        String plain = passwordUtil.decryptInput(password);
        if (user == null || !passwordUtil.verify(plain, user.getPassword())) {
            throw new BizException(ResultCode.PASSWORD_ERROR);
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BizException(ResultCode.USER_DISABLED);
        }

        List<String> roles = listRoleCodes(user.getId());

        // 签发 Access Token（含 userType=ADMIN）
        String token = jwtUtil.generateAccessToken(user.getId(), user.getUsername(),
                UserContext.TYPE_ADMIN, roles);

        // 创建 Refresh Token
        String refreshToken = refreshTokenService.create(
                user.getId(), UserContext.TYPE_ADMIN, device, ip);

        // 更新最后登录时间
        user.setLastLoginTime(LocalDateTime.now());
        user.setLastLoginIp(ip);
        adminUserMapper.updateById(user);

        log.info("管理员登录: userId={}, username={}", user.getId(), user.getUsername());

        return new AdminLoginResp(token, refreshToken, user.getNickname(),
                UserContext.TYPE_ADMIN, roles);
    }

    /** 列出某 admin 用户的角色 code */
    public List<String> listRoleCodes(Long userId) {
        List<AdminUserRole> userRoles = adminUserRoleMapper.selectList(
                new LambdaQueryWrapper<AdminUserRole>().eq(AdminUserRole::getUserId, userId));
        if (userRoles.isEmpty()) return Collections.emptyList();
        List<Long> roleIds = userRoles.stream().map(AdminUserRole::getRoleId).toList();
        return adminRoleMapper.selectBatchIds(roleIds).stream()
                .map(AdminRole::getCode)
                .filter(c -> c != null && !c.isBlank())
                .toList();
    }
}
