package com.zzdzz.auth.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.auth.admin.api.vo.AdminLoginResp;
import com.zzdzz.auth.admin.persistence.entity.AdminRoleDO;
import com.zzdzz.auth.admin.persistence.entity.AdminUserDO;
import com.zzdzz.auth.admin.persistence.entity.AdminUserRoleDO;
import com.zzdzz.auth.admin.persistence.mapper.AdminRoleMapper;
import com.zzdzz.auth.admin.persistence.mapper.AdminUserMapper;
import com.zzdzz.auth.admin.persistence.mapper.AdminUserRoleMapper;
import com.zzdzz.auth.shared.cache.TokenCacheService;
import com.zzdzz.auth.shared.persistence.entity.SysRefreshTokenDO;
import com.zzdzz.auth.shared.service.SharedRefreshTokenService;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.jwt.JwtUtil;
import com.zzdzz.common.result.ResultCode;
import com.zzdzz.common.util.PasswordUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.OffsetDateTime;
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
    private final TokenCacheService tokenCacheService;

    public AdminLoginResp login(String username, String password, String device, String ip) {
        AdminUserDO user = adminUserMapper.selectOne(
                new LambdaQueryWrapper<AdminUserDO>()
                        .eq(AdminUserDO::getUsername, username)
                        .eq(AdminUserDO::getDeleted, (short) 0));

        String plain = passwordUtil.decryptInput(password);
        if (user == null || !passwordUtil.verify(plain, user.getPasswordHash())) {
            throw new BizException(ResultCode.PASSWORD_ERROR);
        }
        if (user.getStatus() != null && user.getStatus() == (short) 0) {
            throw new BizException(ResultCode.USER_DISABLED);
        }

        List<String> roles = listRoleCodes(user.getId());

        String token = jwtUtil.generateAccessToken(user.getId(), user.getUsername(),
                UserContext.TYPE_ADMIN, roles);

        // 把 access token 写入 Redis 缓存 → 后台重启 / JWT 密钥轮换时仍可放行
        tokenCacheService.putOnIssue(token, user.getId(), user.getUsername(),
                UserContext.TYPE_ADMIN, roles, jwtUtil.getAccessExpireMinutes());

        String refreshToken = refreshTokenService.create(
                user.getId(), UserContext.TYPE_ADMIN, device, ip);

        user.setLastLoginTime(OffsetDateTime.now());
        user.setLastLoginIp(ip);
        adminUserMapper.updateById(user);

        log.info("管理员登录: userId={}, username={}", user.getId(), user.getUsername());

        return new AdminLoginResp(token, refreshToken, user.getNickname(),
                UserContext.TYPE_ADMIN, roles);
    }

    /**
     * 用 Refresh Token 刷新登录态：返回新的 access token + 旋转后的新 refresh token。
     *
     * <p>前端在 access token 过期后（默认 30 分钟）自动调用此接口静默续期，
     * 从而在程序重启 / 长时间闲置后无需强制重新登录。
     */
    public AdminLoginResp refresh(String refreshTokenStr) {
        SysRefreshTokenDO rotated = refreshTokenService.validateAndRotate(refreshTokenStr);
        if (!UserContext.TYPE_ADMIN.equals(rotated.getUserType())) {
            throw new BizException(ResultCode.FORBIDDEN);
        }
        AdminUserDO user = adminUserMapper.selectById(rotated.getUserId());
        if (user == null) {
            throw new BizException(ResultCode.USER_NOT_FOUND);
        }
        if (user.getStatus() != null && user.getStatus() == (short) 0) {
            throw new BizException(ResultCode.USER_DISABLED);
        }

        List<String> roles = listRoleCodes(user.getId());
        String token = jwtUtil.generateAccessToken(user.getId(), user.getUsername(),
                UserContext.TYPE_ADMIN, roles);
        tokenCacheService.putOnIssue(token, user.getId(), user.getUsername(),
                UserContext.TYPE_ADMIN, roles, jwtUtil.getAccessExpireMinutes());

        log.info("管理员刷新 token: userId={}, username={}", user.getId(), user.getUsername());
        return new AdminLoginResp(token, rotated.getToken(), user.getNickname(),
                UserContext.TYPE_ADMIN, roles);
    }

    /** 列出某 admin 用户的角色 code */
    public List<String> listRoleCodes(Long userId) {
        List<AdminUserRoleDO> userRoles = adminUserRoleMapper.selectList(
                new LambdaQueryWrapper<AdminUserRoleDO>().eq(AdminUserRoleDO::getUserId, userId));
        if (userRoles.isEmpty()) return Collections.emptyList();
        List<Long> roleIds = userRoles.stream().map(AdminUserRoleDO::getRoleId).toList();
        return adminRoleMapper.selectByIds(roleIds).stream()
                .map(AdminRoleDO::getCode)
                .filter(c -> c != null && !c.isBlank())
                .toList();
    }
}