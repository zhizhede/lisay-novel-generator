package com.zzdzz.auth.admin.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.auth.admin.persistence.entity.AdminRolePermissionDO;
import com.zzdzz.auth.shared.dto.RolePermissionRow;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

@Mapper
public interface AdminRolePermissionMapper extends BaseMapper<AdminRolePermissionDO> {

    /**
     * 加载所有有效的（role_deleted=0, perm_deleted=0, status=1）role-permission 行。
     * <p>PermissionAspect 在 @PostConstruct 调用一次，启动期注入 ROLE_PERMISSIONS。
     */
    @Select("""
            SELECT r.code AS role_code, p.code AS perm_code
              FROM sys_admin_role_permission rp
              JOIN sys_admin_role r        ON r.id = rp.role_id
              JOIN sys_admin_permission p  ON p.id = rp.permission_id
             WHERE rp.deleted = 0
               AND r.deleted  = 0
               AND p.deleted  = 0
               AND r.status   = 1
               AND p.status   = 1
            """)
    List<RolePermissionRow> selectActiveRolePermissions();

    /**
     * 按 role_id 列表查所有 permission_id（去重）。
     *
     * <p>用于 AdminMeService：当前用户 → role_ids → perm_ids。
     */
    @Select("""
            <script>
            SELECT DISTINCT permission_id
              FROM sys_admin_role_permission
             WHERE deleted = 0
               AND role_id IN
               <foreach collection='roleIds' item='rid' open='(' separator=',' close=')'>
                   #{rid}
               </foreach>
            </script>
            """)
    List<Long> selectPermissionIdsByRoleIds(@Param("roleIds") Collection<Long> roleIds);
}