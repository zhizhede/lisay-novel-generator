package com.zzdzz.auth.client.controller;

import com.zzdzz.auth.client.api.vo.UserInfoResp;
import com.zzdzz.auth.client.persistence.entity.ClientUserDO;
import com.zzdzz.auth.client.persistence.mapper.ClientUserMapper;
import com.zzdzz.auth.client.service.ClientAuthService;
import com.zzdzz.auth.shared.cache.TokenCacheService;
import com.zzdzz.auth.shared.service.SharedRefreshTokenService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.jwt.JwtHeaderExtractor;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;

/**
 * Client 端业务接口（需登录，必须是 CLIENT 类型 token）。
 */
@RestController
@RequestMapping("/api/client")
@RequiredArgsConstructor
public class ClientController {

    private final ClientUserMapper clientUserMapper;
    private final ClientAuthService clientAuthService;
    private final SharedRefreshTokenService refreshTokenService;
    private final TokenCacheService tokenCacheService;
    private final JwtHeaderExtractor jwtHeaderExtractor;

    /** 获取当前登录用户信息 */
    @GetMapping("/me")
    public Result<UserInfoResp> me() {
        Long uid = UserContext.getUserId();
        if (uid == null) throw new BizException(ResultCode.UNAUTHORIZED);
        ClientUserDO user = clientUserMapper.selectById(uid);
        if (user == null || user.getDeleted() == (short) 1) {
            throw new BizException(ResultCode.USER_NOT_FOUND);
        }
        List<String> roles = clientAuthService.listRoleCodes(uid);
        return Result.success(UserInfoResp.builder()
                .id(user.getId())
                .username(user.getUsername())
                .nickname(user.getNickname())
                .email(user.getEmail())
                .avatar(user.getAvatar())
                .roles(roles)
                .build());
    }

    /** 客户端小说列表（示例：受 @DataScope 控制，按 user_id 过滤） */
    @GetMapping("/novels")
    @RequiresPermission("client:novel:list")
    public Result<List<String>> listMyNovels() {
        // TODO(真正的折纸): 接入小说业务表后，MyBatis-Plus + DataScope 会自动注入 user_id 过滤
        return Result.success(Collections.emptyList());
    }

    /**
     * 登出：双清（access token 缓存 + refresh token 撤销）。
     *
     * <p>access token 缓存主动失效后，即便 JWT 还没过期，下次请求也会被拒；
     * refresh token 撤销后无法再签发新 access token。
     */
    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request) {
        // 1) 撤销当前 access token 的 Redis 缓存
        jwtHeaderExtractor.extract(request).ifPresent(tokenCacheService::invalidate);
        // 2) 撤销本端本用户所有 refresh token
        refreshTokenService.revokeAllForCurrent();
        return Result.success();
    }
}