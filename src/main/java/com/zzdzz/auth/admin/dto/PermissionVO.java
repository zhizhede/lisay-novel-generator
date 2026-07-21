package com.zzdzz.auth.admin.dto;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PermissionVO {
    private Long id;
    /** ADMIN 或 CLIENT */
    private String userType;
    private String code;
    private String name;
    private Integer status;
}
