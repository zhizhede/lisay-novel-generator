package com.zzdzz.auth.shared.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.auth.shared.persistence.entity.SysUserRoleDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 共享用户-角色绑定 Mapper（对应 sys_user_role 表，P3 RBAC v2 重构）。
 *
 * <p>[P3-2026-08-16] Phase 1 仅创建不接入,Phase 3 接入。
 *
 * @see SysUserRoleDO
 */
@Mapper
public interface SysUserRoleMapper extends BaseMapper<SysUserRoleDO> {

    /**
     * 按 user_id 查 role_codes（替代 {@code ClientUserRoleMapper.selectRoleCodesByUserId}）。
     *
     * <p>id 偏移：新表 client 端 user_role id 已 +10000，所以查 user_id=10001 起的。
     */
    @Select("""
            SELECT DISTINCT r.code
              FROM sys_user_role ur
              JOIN sys_role r ON r.id = ur.role_id AND r.deleted = 0 AND r.status = 1
             WHERE ur.user_id = #{userId}
               AND ur.deleted = 0
            """)
    List<String> selectRoleCodesByUserId(@Param("userId") Long userId);
}