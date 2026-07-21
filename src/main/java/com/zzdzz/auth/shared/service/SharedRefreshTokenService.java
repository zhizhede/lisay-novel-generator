package com.zzdzz.auth.shared.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zzdzz.auth.shared.entity.SysRefreshToken;
import com.zzdzz.auth.shared.mapper.SysRefreshTokenMapper;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 共享 Refresh Token 服务：admin 和 client 共用，靠 user_type 区分。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SharedRefreshTokenService {

    private static final String REDIS_KEY_PREFIX = "refresh:token:";

    private final SysRefreshTokenMapper mapper;
    private final RedisTemplate<String, Object> redisTemplate;

    @Value("${jwt.refresh-expire-days}")
    private long refreshExpireDays;

    /** 创建 Refresh Token */
    public String create(Long userId, String userType, String device, String ip) {
        String token = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expiresAt = now.plusDays(refreshExpireDays);

        SysRefreshToken record = new SysRefreshToken();
        record.setUserId(userId);
        record.setUserType(userType);
        record.setToken(token);
        record.setDevice(device);
        record.setIp(ip);
        record.setExpiresAt(expiresAt);
        record.setRevoked(0);
        mapper.insert(record);

        // Redis: key = refresh:token:{token} -> userId
        redisTemplate.opsForValue().set(
                REDIS_KEY_PREFIX + token,
                userId,
                refreshExpireDays,
                TimeUnit.DAYS
        );
        return token;
    }

    /**
     * 校验 + 旋转：撤销旧 Token 签发新 Token
     */
    @Transactional
    public SysRefreshToken validateAndRotate(String oldToken) {
        Object cached = redisTemplate.opsForValue().get(REDIS_KEY_PREFIX + oldToken);
        if (cached == null) {
            SysRefreshToken record = mapper.selectOne(
                    new LambdaQueryWrapper<SysRefreshToken>().eq(SysRefreshToken::getToken, oldToken));
            if (record == null) {
                throw new BizException(ResultCode.REFRESH_TOKEN_INVALID);
            }
            if (record.getRevoked() == 1) {
                throw new BizException(ResultCode.REFRESH_TOKEN_INVALID, "Token 已被撤销");
            }
            if (record.getExpiresAt().isBefore(LocalDateTime.now())) {
                throw new BizException(ResultCode.REFRESH_TOKEN_INVALID, "Token 已过期");
            }
            throw new BizException(ResultCode.REFRESH_TOKEN_INVALID);
        }

        // 撤销旧 Token
        mapper.update(null, new LambdaUpdateWrapper<SysRefreshToken>()
                .eq(SysRefreshToken::getToken, oldToken)
                .set(SysRefreshToken::getRevoked, 1));
        redisTemplate.delete(REDIS_KEY_PREFIX + oldToken);

        // 查原记录拿 user_type
        SysRefreshToken old = mapper.selectOne(
                new LambdaQueryWrapper<SysRefreshToken>().eq(SysRefreshToken::getToken, oldToken));
        if (old == null) {
            throw new BizException(ResultCode.REFRESH_TOKEN_INVALID);
        }
        Long userId = old.getUserId();
        String newToken = create(userId, old.getUserType(), old.getDevice(), old.getIp());

        SysRefreshToken result = new SysRefreshToken();
        result.setToken(newToken);
        result.setUserId(userId);
        result.setUserType(old.getUserType());
        result.setExpiresAt(LocalDateTime.now().plusDays(refreshExpireDays));
        return result;
    }

    /** 撤销某端某用户的所有 Token */
    public void revokeAll(Long userId, String userType) {
        mapper.update(null, new LambdaUpdateWrapper<SysRefreshToken>()
                .eq(SysRefreshToken::getUserId, userId)
                .eq(SysRefreshToken::getUserType, userType)
                .eq(SysRefreshToken::getRevoked, 0)
                .set(SysRefreshToken::getRevoked, 1));
        log.info("Revoked all refresh tokens for userId={}, userType={}", userId, userType);
    }

    /** 便捷：撤销当前端当前用户（按当前线程的 userType） */
    public void revokeAllForCurrent() {
        Long userId = UserContext.getUserId();
        String userType = UserContext.getUserType();
        if (userId != null && userType != null) {
            revokeAll(userId, userType);
        }
    }
}
