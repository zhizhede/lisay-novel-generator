package com.zzdzz.auth.client.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.auth.client.persistence.entity.ClientRolePermissionDO;
import com.zzdzz.auth.shared.dto.RolePermissionRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ClientRolePermissionMapper extends BaseMapper<ClientRolePermissionDO> {

    /**
     * 加载所有有效的（role_deleted=0, perm_deleted=0, status=1）role-permission 行。
     */
    @Select("""
            SELECT r.code AS role_code, p.code AS perm_code
              FROM sys_client_role_permission rp
              JOIN sys_client_role r        ON r.id = rp.role_id
              JOIN sys_client_permission p  ON p.id = rp.permission_id
             WHERE rp.deleted = 0
               AND r.deleted  = 0
               AND p.deleted  = 0
               AND r.status   = 1
               AND p.status   = 1
            """)
    List<RolePermissionRow> selectActiveRolePermissions();
}