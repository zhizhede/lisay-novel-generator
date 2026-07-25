package com.zzdzz.auth.admin.api.vo;

import lombok.Value;

/**
 * 重置密码响应（返回系统生成的新密码）。
 */
@Value
public class ResetPasswordResp {
    String newPassword;
}