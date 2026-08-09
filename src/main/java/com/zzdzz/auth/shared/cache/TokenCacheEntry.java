package com.zzdzz.auth.shared.cache;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * Token 缓存条目（Redis 中存储的访问令牌上下文）。
 *
 * <p>设计目标：把 JWT 中的核心 claim 缓存到 Redis，
 * 这样在后台重启 / JWT 签名密钥轮换等场景下，
 * AuthInterceptor 可以从缓存直接命中 UserContext，
 * 避免重新解析或重新颁发令牌。
 *
 * <p>字段语义：
 * <ul>
 *   <li>{@code userId} / {@code username} / {@code userType} —— 与 JWT subject + claim 对齐</li>
 *   <li>{@code roles} —— 当前生效角色码列表</li>
 *   <li>{@code expiresAtEpochMs} —— 访问令牌到期时间戳（毫秒），用于缓存 TTL 对齐</li>
 * </ul>
 *
 * <p>注意：本类为缓存层 VO（不放 api/ 包下，避免泄漏到对外接口），
 * 实现 {@link Serializable} 是兜底策略；正常路径走 Jackson JSON 序列化。
 */
@Data
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public class TokenCacheEntry implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 用户主键 ID */
    private Long userId;

    /** 用户名（登录名） */
    private String username;

    /** 用户类型：{@code ADMIN} / {@code CLIENT} */
    private String userType;

    /** 当前角色码列表（不可为 null，空列表表示无角色） */
    private List<String> roles;

    /** 访问令牌到期时间（毫秒 epoch），用于对齐 Redis TTL */
    private long expiresAtEpochMs;

    /**
     * 安全 getter：返回不可变视图，防止调用方误改缓存。
     */
    public List<String> getRoles() {
        return roles == null ? Collections.emptyList() : Collections.unmodifiableList(roles);
    }
}