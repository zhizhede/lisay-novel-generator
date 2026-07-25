package com.zzdzz.auth.client.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.auth.client.api.vo.LoginResp;
import com.zzdzz.auth.client.persistence.entity.ClientRoleDO;
import com.zzdzz.auth.client.persistence.entity.ClientUserDO;
import com.zzdzz.auth.client.persistence.entity.ClientUserRoleDO;
import com.zzdzz.auth.client.persistence.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientUserMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientUserRoleMapper;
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
        ClientUserDO user = clientUserMapper.selectOne(
                new LambdaQueryWrapper<ClientUserDO>()
                        .eq(ClientUserDO::getUsername, username)
                        .eq(ClientUserDO::getDeleted, (short) 0));

        String plain = passwordUtil.decryptInput(password);
        if (user == null || !passwordUtil.verify(plain, user.getPasswordHash())) {
            throw new BizException(ResultCode.PASSWORD_ERROR);
        }
        if (user.getStatus() != null && user.getStatus() == (short) 0) {
            throw new BizException(ResultCode.USER_DISABLED);
        }

        List<String> roles = listRoleCodes(user.getId());

        String token = jwtUtil.generateAccessToken(user.getId(), user.getUsername(),
                UserContext.TYPE_CLIENT, roles);
        String refreshToken = refreshTokenService.create(
                user.getId(), UserContext.TYPE_CLIENT, device, ip);

        user.setLastLoginTime(OffsetDateTime.now());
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
        SysRefreshTokenDO rotated = refreshTokenService.validateAndRotate(refreshTokenStr);
        Long uid = rotated.getUserId();
        List<String> roles;
        String username;
        if (UserContext.TYPE_CLIENT.equals(rotated.getUserType())) {
            ClientUserDO u = clientUserMapper.selectById(uid);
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
        List<ClientUserRoleDO> userRoles = clientUserRoleMapper.selectList(
                new LambdaQueryWrapper<ClientUserRoleDO>().eq(ClientUserRoleDO::getUserId, userId));
        if (userRoles.isEmpty()) return Collections.emptyList();
        List<Long> roleIds = userRoles.stream().map(ClientUserRoleDO::getRoleId).toList();
        return clientRoleMapper.selectBatchIds(roleIds).stream()
                .map(ClientRoleDO::getCode)
                .filter(c -> c != null && !c.isBlank())
                .toList();
    }
}