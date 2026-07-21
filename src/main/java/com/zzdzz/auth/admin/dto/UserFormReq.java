package com.zzdzz.auth.admin.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * Admin 端创建/更新用户的统一请求。
 * <p>
 * 同时支持 admin 用户和 client 用户，由 userType 字段标识。
 */
@Data
public class UserFormReq {

    /** ADMIN 或 CLIENT */
    @NotBlank
    private String userType;

    /** 创建时必填，更新时忽略 */
    @Size(min = 3, max = 50)
    private String username;

    /** 创建时必填（明文），更新时为空表示不改 */
    private String password;

    @NotBlank
    private String nickname;

    @Email
    private String email;

    private String phone;

    /** 1=启用 0=禁用（创建默认 1） */
    private Integer status;

    /** 要分配的角色 ID 列表（会全量替换已有角色） */
    private List<Long> roleIds;
}
