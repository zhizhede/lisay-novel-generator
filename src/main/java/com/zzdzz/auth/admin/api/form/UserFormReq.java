package com.zzdzz.auth.admin.api.form;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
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
    @Pattern(regexp = "^(ADMIN|CLIENT)$", message = "userType 必须是 ADMIN 或 CLIENT")
    private String userType;

    @NotBlank
    @Size(min = 3, max = 32, message = "username 长度 3-32")
    @Pattern(regexp = "^[a-zA-Z0-9_-]+$", message = "username 只能含字母数字下划线连字符")
    private String username;

    @Size(max = 32)
    private String nickname;

    @Email
    @Size(max = 100)
    private String email;

    @Pattern(regexp = "^[0-9+\\- ]{6,20}$", message = "phone 格式不正确")
    private String phone;

    /** 创建时必填；更新时为空表示不修改 */
    @Size(min = 8, max = 64)
    private String password;

    private Integer status;

    /** 关联的角色 ID 列表（保存时全量替换） */
    private List<Long> roleIds;
}