package com.zzdzz.auth.client.api.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 客户端用户注册请求（POST /api/auth/register）。
 *
 * <p>校验规则与前端 {@code views/Auth.vue} 保持一致：
 * <ul>
 *   <li>username：4-20 位字母/数字/下划线</li>
 *   <li>password：6-20 位任意字符（纯数字也行）</li>
 *   <li>confirmPassword：与 password 一致</li>
 * </ul>
 *
 * <p>注册成功后不返回 token，要求前端再走一次登录走统一 JWT 签发流程。
 *
 * @author novel-generator
 */
@Data
public class RegisterReq {

    /** 用户名（4-20 位字母/数字/下划线） */
    @NotBlank(message = "用户名不能为空")
    @Pattern(regexp = "^[a-zA-Z0-9_]{4,20}$",
            message = "用户名必须是 4-20 位字母、数字或下划线")
    private String username;

    /** 密码（6-20 位任意字符，纯数字也行） */
    @NotBlank(message = "密码不能为空")
    @Size(min = 6, max = 20, message = "密码长度必须是 6-20 位")
    private String password;

    /** 确认密码（前端先校验一致，后端再次兜底） */
    @NotBlank(message = "确认密码不能为空")
    private String confirmPassword;
}