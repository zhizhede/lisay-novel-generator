package com.zzdzz.auth.admin.api.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

import java.util.List;

/**
 * Admin 端创建/更新角色的统一请求。
 * <p>
 * 同时支持 admin 角色和 client 角色，由 userType 字段标识。
 */
@Data
public class RoleFormReq {

    /** ADMIN 或 CLIENT */
    @NotBlank
    private String userType;

    @NotBlank
    @Pattern(regexp = "^[A-Z_]{2,50}$", message = "code 必须是大写字母+下划线")
    private String code;

    @NotBlank
    private String name;

    private String description;

    private Integer sortOrder;

    private Integer status;

    /** 关联的权限 ID 列表（保存时全量替换） */
    private List<Long> permissionIds;
}