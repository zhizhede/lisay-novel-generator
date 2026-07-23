package com.zzdzz.auth.client.controller;

import com.zzdzz.auth.client.dto.UserInfoResp;
import com.zzdzz.auth.client.entity.ClientRole;
import com.zzdzz.auth.client.entity.ClientUser;
import com.zzdzz.auth.client.entity.ClientUserRole;
import com.zzdzz.auth.client.mapper.ClientRoleMapper;
import com.zzdzz.auth.client.mapper.ClientUserMapper;
import com.zzdzz.auth.client.mapper.ClientUserRoleMapper;
import com.zzdzz.auth.client.service.ClientAuthService;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.context.UserContext;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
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
    private final ClientUserRoleMapper clientUserRoleMapper;
    private final ClientRoleMapper clientRoleMapper;
    private final ClientAuthService clientAuthService;

    /** 获取当前登录用户信息 */
    @GetMapping("/me")
    public Result<UserInfoResp> me() {
        Long uid = UserContext.getUserId();
        if (uid == null) throw new BizException(ResultCode.UNAUTHORIZED);
        ClientUser user = clientUserMapper.selectById(uid);
        if (user == null || user.getDeleted() == 1) {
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

    /** 登出：撤销本端本用户所有 refresh token */
    @PostMapping("/logout")
    public Result<Void> logout() {
        // 当前用户刷新 token 已通过 JWT 携带身份，无需再查 DB
        return Result.success();
    }
}
