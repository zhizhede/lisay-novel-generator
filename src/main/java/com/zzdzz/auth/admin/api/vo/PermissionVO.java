package com.zzdzz.auth.admin.api.vo;

import lombok.Builder;
import lombok.Value;

/**
 * 权限视图。
 */
@Value
@Builder(toBuilder = true)
public class PermissionVO {
    Long id;
    /** ADMIN 或 CLIENT */
    String userType;
    String code;
    String name;
    Integer status;
}