package com.zzdzz.common.context;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * 当前请求用户上下文（ThreadLocal）。
 * <p>
 * AuthInterceptor 解析 JWT 后写入，Controller / Service 内可直接取用。
 */
public class UserContext {

    /** 用户类型：ADMIN / CLIENT */
    public static final String TYPE_ADMIN = "ADMIN";
    public static final String TYPE_CLIENT = "CLIENT";

    private static final ThreadLocal<CurrentUser> HOLDER = new ThreadLocal<>();

    public static void set(Long userId, String username, String userType, List<String> roles) {
        HOLDER.set(new CurrentUser(userId, username, userType, roles));
    }

    public static Long getUserId() {
        CurrentUser u = HOLDER.get();
        return u == null ? null : u.getUserId();
    }

    public static String getUsername() {
        CurrentUser u = HOLDER.get();
        return u == null ? null : u.getUsername();
    }

    public static String getUserType() {
        CurrentUser u = HOLDER.get();
        return u == null ? null : u.getUserType();
    }

    public static List<String> getRoles() {
        CurrentUser u = HOLDER.get();
        return u == null ? List.of() : u.getRoles();
    }

    public static boolean isAdmin() {
        return TYPE_ADMIN.equals(getUserType());
    }

    public static boolean isClient() {
        return TYPE_CLIENT.equals(getUserType());
    }

    public static void clear() {
        HOLDER.remove();
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CurrentUser {
        private Long userId;
        private String username;
        private String userType;
        private List<String> roles;
    }
}
