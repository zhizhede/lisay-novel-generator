package com.zzdzz.auth.client.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.auth.client.dto.LoginResp;
import com.zzdzz.auth.client.entity.ClientRole;
import com.zzdzz.auth.client.entity.ClientUser;
import com.zzdzz.auth.client.entity.ClientUserRole;
import com.zzdzz.auth.client.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.mapper.ClientUserMapper;
import com.zzdzz.auth.client.mapper.ClientUserRoleMapper;
import com.zzdzz.auth.shared.entity.SysRefreshToken;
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
 * Client 端登录服务。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientAuthService {

    private final ClientUserMapper clientUserMapper;
    private final ClientUserRoleMapper clientUserRoleMapper;
    private final ClientRoleMapper clientRoleMapper;
    private final JwtUtil jwtUtil;
    private final SharedRefreshTokenService refreshTokenService;
    private final PasswordUtil passwordUtil;

    public LoginResp login(String username, String password, String device, String ip) {
        ClientUser user = clientUserMapper.selectOne(
                new LambdaQueryWrapper<ClientUser>()
                        .eq(ClientUser::getUsername, username)
                        .eq(ClientUser::getDeleted, 0));

        // 加密开关：true → RSA 解密；false → 原样
        String plain = passwordUtil.decryptInput(password);
        if (user == null || !passwordUtil.verify(plain, user.getPassword())) {
            throw new BizException(ResultCode.PASSWORD_ERROR);
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            throw new BizException(ResultCode.USER_DISABLED);
        }

        List<String> roles = listRoleCodes(user.getId());

        String token = jwtUtil.generateAccessToken(user.getId(), user.getUsername(),
                UserContext.TYPE_CLIENT, roles);
        String refreshToken = refreshTokenService.create(
                user.getId(), UserContext.TYPE_CLIENT, device, ip);

        user.setLastLoginTime(LocalDateTime.now());
        user.setLastLoginIp(ip);
        clientUserMapper.updateById(user);

        log.info("客户端登录: userId={}, username={}", user.getId(), user.getUsername());

        return new LoginResp(token, refreshToken, user.getId(), user.getUsername(),
                user.getNickname(), UserContext.TYPE_CLIENT, roles);
    }

    /**
     * 用 Refresh Token 刷新：返回新的 access token + 新 refresh token。
     */
    public LoginResp refresh(String refreshTokenStr) {
        SysRefreshToken rotated = refreshTokenService.validateAndRotate(refreshTokenStr);
        // 重新查用户（重新签 token 里的 username/roles）
        Long uid = rotated.getUserId();
        List<String> roles;
        String username;
        if (UserContext.TYPE_CLIENT.equals(rotated.getUserType())) {
            ClientUser u = clientUserMapper.selectById(uid);
            if (u == null || u.getDeleted() == 1) {
                throw new BizException(ResultCode.USER_NOT_FOUND);
            }
            username = u.getUsername();
            roles = listRoleCodes(uid);
        } else {
            throw new BizException(ResultCode.FORBIDDEN, "client 端不接受非 CLIENT token");
        }
        String newAccess = jwtUtil.generateAccessToken(uid, username,
                UserContext.TYPE_CLIENT, roles);
        return new LoginResp(newAccess, rotated.getToken(), uid, username,
                username, UserContext.TYPE_CLIENT, roles);
    }

    public List<String> listRoleCodes(Long userId) {
        List<ClientUserRole> userRoles = clientUserRoleMapper.selectList(
                new LambdaQueryWrapper<ClientUserRole>().eq(ClientUserRole::getUserId, userId));
        if (userRoles.isEmpty()) return Collections.emptyList();
        List<Long> roleIds = userRoles.stream().map(ClientUserRole::getRoleId).toList();
        return clientRoleMapper.selectBatchIds(roleIds).stream()
                .map(ClientRole::getCode)
                .filter(c -> c != null && !c.isBlank())
                .toList();
    }
}
