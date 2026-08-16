package com.zzdzz.auth.shared.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.auth.shared.dto.RolePermissionRow;
import com.zzdzz.auth.shared.persistence.entity.SysRolePermissionDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Collection;
import java.util.List;

/**
 * 共享角色-权限绑定 Mapper（对应 sys_role_permission 表，P3 RBAC v2 重构）。
 *
 * <p>[P3-2026-08-16] 关键方法 {@link #selectActiveRolePermissions()} 是
 * Phase 2 新 SysPermissionAspect 启动期调用的入口，替代老
 * {@code AdminRolePermissionMapper.selectActiveRolePermissions()} +
 * {@code ClientRolePermissionMapper.selectActiveRolePermissions()} 两个调用。
 *
 * <p>Phase 3 还新增 {@link #selectPermissionCodesByRoleCodes} 给 ClientMeService 用。
 */
@Mapper
public interface SysRolePermissionMapper extends BaseMapper<SysRolePermissionDO> {

    @Select("""
            SELECT r.code AS role_code, p.code AS perm_code
              FROM sys_role_permission rp
              JOIN sys_role r        ON r.id = rp.role_id
              JOIN sys_permission p  ON p.id = rp.permission_id
             WHERE rp.deleted = 0
               AND r.deleted  = 0
               AND p.deleted  = 0
               AND r.status   = 1
               AND p.status   = 1
            """)
    List<RolePermissionRow> selectActiveRolePermissions();

    @Select("""
            <script>
            SELECT DISTINCT p.code
              FROM sys_role_permission rp
              JOIN sys_role r       ON r.id = rp.role_id
              JOIN sys_permission p ON p.id = rp.permission_id
             WHERE rp.deleted = 0
               AND r.deleted  = 0
               AND p.deleted  = 0
               AND r.status   = 1
               AND p.status   = 1
               AND r.code IN
               <foreach collection='roleCodes' item='rc' open='(' separator=',' close=')'>
                   #{rc}
               </foreach>
            </script>
            """)
    List<String> selectPermissionCodesByRoleCodes(@Param("roleCodes") Collection<String> roleCodes);
}