package com.zzdzz.common.result;

import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 业务状态码
 * <pre>
 *   0      成功
 *   1xxx   认证 / 权限
 *   2xxx   业务校验
 *   3xxx   系统异常
 * </pre>
 */
@Getter
@AllArgsConstructor
public enum ResultCode {

    SUCCESS(0, "success"),

    // 1xxx 认证 / 权限
    UNAUTHORIZED(1001, "未登录或登录已过期"),
    TOKEN_INVALID(1002, "Token 无效"),
    TOKEN_EXPIRED(1003, "Token 已过期"),
    REFRESH_TOKEN_INVALID(1004, "Refresh Token 无效或已过期"),
    FORBIDDEN(1005, "无权限访问"),
    USER_DISABLED(1006, "账号已被禁用"),
    USER_NOT_FOUND(1007, "用户不存在"),
    PASSWORD_ERROR(1008, "用户名或密码错误"),

    // 2xxx 业务
    BAD_REQUEST(2000, "请求参数错误"),
    DATA_NOT_FOUND(2001, "数据不存在"),
    DATA_ALREADY_EXISTS(2002, "数据已存在"),

    // 3xxx 系统
    INTERNAL_ERROR(3000, "服务器内部错误");

    private final int code;
    private final String message;
}