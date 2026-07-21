package com.zzdzz.auth.admin.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class UserVO {
    private Long id;
    /** ADMIN 或 CLIENT */
    private String userType;
    private String username;
    private String nickname;
    private String email;
    private String phone;
    private Integer status;
    /** 角色 code 列表（来自 sys_admin_role / sys_client_role） */
    private List<String> roles;
    private List<Long> roleIds;
    private LocalDateTime lastLoginTime;
    private LocalDateTime createdAt;
}
