package com.zzdzz.auth.client.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.auth.client.api.form.RegisterReq;
import com.zzdzz.auth.client.api.vo.LoginResp;
import com.zzdzz.auth.client.persistence.entity.ClientRoleDO;
import com.zzdzz.auth.client.persistence.entity.ClientUserDO;
import com.zzdzz.auth.client.persistence.entity.ClientUserRoleDO;
import com.zzdzz.auth.client.persistence.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientUserMapper;
import com.zzdzz.auth.client.persistence.mapper.ClientUserRoleMapper;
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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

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
    private final TokenCacheService tokenCacheService;

    /** 默认客户端用户角色 code（对应 {@code sys_client_role.code}，由 init 数据保证存在） */
    private static final String DEFAULT_USER_ROLE_CODE = "USER";

    /**
     * 客户端用户注册。
     *
     * <p>流程：
     * <ol>
     *   <li>确认密码一致性（前端已校验，后端兜底）</li>
     *   <li>预检 username 唯一性（避免依赖 DB 异常做流程控制）</li>
     *   <li>插入 {@code sys_client_user}（密码 BCrypt）</li>
     *   <li>按 {@code code='USER'} 查找默认角色 → 写入 {@code sys_client_user_role}</li>
     * </ol>
     *
     * <p>角色查找按 {@code code} 而非硬编码 {@code id}：
     * <ul>
     *   <li>对 init SQL 零依赖（id 自增错乱、手工建库都不影响）</li>
     *   <li>符合规约"按业务 code 引用角色"原则</li>
     * </ul>
     *
     * <p>注册成功后不返回 token，由前端再走一次 {@link #login} 走统一 JWT 签发。
     *
     * @param req 注册请求
     * @throws BizException {@code CLIENT_USER_ALREADY_EXISTS} / {@code PASSWORD_NOT_MATCH}
     *                     / {@code INTERNAL_ERROR}（默认 USER 角色未初始化）
     */
    @Transactional(rollbackFor = Exception.class)
    public void register(RegisterReq req) {
        // 1. 先解密两个密码（RSA 开启时前端传密文），再比较一致性（前端校验后端兜底）
        //    注意：不能直接对密文 equals —— RSA 随机填充会让两次加密同一明文产生不同密文
        String plainPassword = passwordUtil.decryptInput(req.getPassword());
        String plainConfirm = passwordUtil.decryptInput(req.getConfirmPassword());
        if (plainPassword == null || !plainPassword.equals(plainConfirm)) {
            throw new BizException(ResultCode.PASSWORD_NOT_MATCH);
        }

        // 2. 预检 username 唯一性（DB 软唯一索引兜底）
        ClientUserDO existed = clientUserMapper.selectOne(
                new LambdaQueryWrapper<ClientUserDO>()
                        .eq(ClientUserDO::getUsername, req.getUsername())
                        .eq(ClientUserDO::getDeleted, (short) 0));
        if (existed != null) {
            throw new BizException(ResultCode.CLIENT_USER_ALREADY_EXISTS);
        }

        // 3. 插入用户（密码 BCrypt 哈希明文，昵称默认 = 用户名）
        ClientUserDO user = new ClientUserDO();
        user.setUsername(req.getUsername());
        user.setPasswordHash(passwordUtil.hash(plainPassword));
        user.setNickname(req.getUsername());
        user.setStatus((short) 1); // 启用
        try {
            clientUserMapper.insert(user);
        } catch (DuplicateKeyException e) {
            // 极端情况：并发预检失败，依赖 DB 唯一索引兜底
            throw new BizException(ResultCode.CLIENT_USER_ALREADY_EXISTS);
        }

        // 4. 绑定默认 USER 角色（按 code 查 id，对 init SQL 零依赖）
        ClientRoleDO defaultRole = clientRoleMapper.selectOne(
                new LambdaQueryWrapper<ClientRoleDO>()
                        .eq(ClientRoleDO::getCode, DEFAULT_USER_ROLE_CODE)
                        .eq(ClientRoleDO::getDeleted, (short) 0));
        if (defaultRole == null) {
            // 极端情况：init SQL 没跑或被误删 → 用户注册必须失败，不能让用户卡在"无角色"状态
            throw new BizException(ResultCode.INTERNAL_ERROR,
                    "默认 USER 角色未初始化，请联系管理员检查 sys_client_role 表");
        }
        ClientUserRoleDO userRole = new ClientUserRoleDO();
        userRole.setUserId(user.getId());
        userRole.setRoleId(defaultRole.getId());
        userRole.setStatus((short) 1);
        clientUserRoleMapper.insert(userRole);

        log.info("客户端用户注册成功: username={}, userId={}, roleCode={}",
                req.getUsername(), user.getId(), DEFAULT_USER_ROLE_CODE);
    }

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

        // 把 access token 写入 Redis 缓存 → 后台重启 / JWT 密钥轮换时仍可放行
        tokenCacheService.putOnIssue(token, user.getId(), user.getUsername(),
                UserContext.TYPE_CLIENT, roles, jwtUtil.getAccessExpireMinutes());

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

        // 刷新的 access token 也要写入 Redis 缓存（旧 token 的缓存会随 TTL 自动到期）
        tokenCacheService.putOnIssue(newAccess, uid, username,
                UserContext.TYPE_CLIENT, roles, jwtUtil.getAccessExpireMinutes());

        return new LoginResp(newAccess, rotated.getToken(), uid, username,
                username, UserContext.TYPE_CLIENT, roles);
    }

    public List<String> listRoleCodes(Long userId) {
        List<ClientUserRoleDO> userRoles = clientUserRoleMapper.selectList(
                new LambdaQueryWrapper<ClientUserRoleDO>().eq(ClientUserRoleDO::getUserId, userId));
        if (userRoles.isEmpty()) return Collections.emptyList();
        List<Long> roleIds = userRoles.stream().map(ClientUserRoleDO::getRoleId).toList();
        return clientRoleMapper.selectByIds(roleIds).stream()
                .map(ClientRoleDO::getCode)
                .filter(c -> c != null && !c.isBlank())
                .toList();
    }
}