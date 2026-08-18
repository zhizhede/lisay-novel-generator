package com.zzdzz.auth.shared.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zzdzz.auth.shared.persistence.entity.SysRefreshTokenDO;
import com.zzdzz.auth.shared.persistence.mapper.SysRefreshTokenMapper;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 共享 Refresh Token 服务：admin 和 client 共用，靠 user_type 区分。
 *
 * <p>{@code revoked}（业务撤销标记，0=有效 1=已撤销）与 {@code deleted}
 * （基类软删除标记）职责分离：撤销走业务字段，过期清理由 Redis TTL + DDL DEFAULT 兜底。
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
        OffsetDateTime now = OffsetDateTime.now();
        OffsetDateTime expiresAt = now.plusDays(refreshExpireDays);

        SysRefreshTokenDO record = new SysRefreshTokenDO();
        record.setUserId(userId);
        record.setUserType(userType);
        record.setToken(token);
        record.setDevice(device);
        record.setIp(ip);
        record.setExpiresAt(expiresAt);
        record.setRevoked((short) 0);
        // createTime/updateTime/createdBy/updatedBy/deleted 由 MetaObjectHandler 自动填充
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
    public SysRefreshTokenDO validateAndRotate(String oldToken) {
        Object cached = redisTemplate.opsForValue().get(REDIS_KEY_PREFIX + oldToken);
        if (cached == null) {
            // Redis 兜底：DB 查到有效 token 则重建 Redis 缓存并放行。
            // 覆盖 Redis 重启 / key 过期被驱逐的场景，避免用户被强制登出。
            // 安全性：refresh token 是 128 位随机 UUID，DB 表是唯一真源，
            //        revoked / expiresAt 已在 DB 校验，Redis 仅作性能缓存。
            SysRefreshTokenDO record = mapper.selectOne(
                    new LambdaQueryWrapper<SysRefreshTokenDO>().eq(SysRefreshTokenDO::getToken, oldToken));
            if (record == null) {
                throw new BizException(ResultCode.REFRESH_TOKEN_INVALID);
            }
            if (record.getRevoked() == 1) {
                throw new BizException(ResultCode.REFRESH_TOKEN_INVALID, "Token 已被撤销");
            }
            if (record.getExpiresAt().isBefore(OffsetDateTime.now())) {
                throw new BizException(ResultCode.REFRESH_TOKEN_INVALID, "Token 已过期");
            }
            // DB 有效 → 重建 Redis 缓存（TTL 取剩余有效期），继续走下方正常旋转
            long remainMinutes = Math.max(
                    1L, Duration.between(OffsetDateTime.now(), record.getExpiresAt()).toMinutes());
            redisTemplate.opsForValue().set(
                    REDIS_KEY_PREFIX + oldToken,
                    record.getUserId(),
                    remainMinutes,
                    TimeUnit.MINUTES);
            cached = record.getUserId();
        }

        // 撤销旧 Token
        mapper.update(null, new LambdaUpdateWrapper<SysRefreshTokenDO>()
                .eq(SysRefreshTokenDO::getToken, oldToken)
                .set(SysRefreshTokenDO::getRevoked, (short) 1));
        redisTemplate.delete(REDIS_KEY_PREFIX + oldToken);

        // 查原记录拿 user_type
        SysRefreshTokenDO old = mapper.selectOne(
                new LambdaQueryWrapper<SysRefreshTokenDO>().eq(SysRefreshTokenDO::getToken, oldToken));
        if (old == null) {
            throw new BizException(ResultCode.REFRESH_TOKEN_INVALID);
        }
        Long userId = old.getUserId();
        String newToken = create(userId, old.getUserType(), old.getDevice(), old.getIp());

        SysRefreshTokenDO result = new SysRefreshTokenDO();
        result.setToken(newToken);
        result.setUserId(userId);
        result.setUserType(old.getUserType());
        result.setExpiresAt(OffsetDateTime.now().plusDays(refreshExpireDays));
        return result;
    }

    /** 撤销某端某用户的所有 Token */
    public void revokeAll(Long userId, String userType) {
        mapper.update(null, new LambdaUpdateWrapper<SysRefreshTokenDO>()
                .eq(SysRefreshTokenDO::getUserId, userId)
                .eq(SysRefreshTokenDO::getUserType, userType)
                .eq(SysRefreshTokenDO::getRevoked, (short) 0)
                .set(SysRefreshTokenDO::getRevoked, (short) 1));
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