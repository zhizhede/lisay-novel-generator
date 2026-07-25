package com.zzdzz.auth.admin.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 用户视图（通用 admin + client）。
 */
@Value
@Builder(toBuilder = true)
public class UserVO {
    Long id;
    /** ADMIN 或 CLIENT */
    String userType;
    String username;
    String nickname;
    String email;
    String phone;
    Integer status;
    /** 角色 code 列表（来自 sys_admin_role / sys_client_role） */
    List<String> roles;
    List<Long> roleIds;
    OffsetDateTime lastLoginTime;
    OffsetDateTime createTime;
}