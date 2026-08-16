package com.zzdzz.auth.shared.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.auth.shared.persistence.entity.SysUserDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 共享用户 Mapper（对应 sys_user 表，P3 RBAC v2 重构）。
 *
 * <p>[P3-2026-08-16] Phase 1 仅创建不接入，Phase 2 才在 AuthInterceptor 中启用。
 *
 * @see SysUserDO
 */
@Mapper
public interface SysUserMapper extends BaseMapper<SysUserDO> {

    /**
     * 按 username + user_type 查单个用户（兼容 admin / client 两端登录）。
     *
     * <p>替代 {@code AdminUserMapper.selectByUsername} 与 {@code ClientUserMapper.selectByUsername}。
     */
    @Select("""
            SELECT *
              FROM sys_user
             WHERE username = #{username}
               AND user_type = #{userType}
               AND deleted = 0
             LIMIT 1
            """)
    SysUserDO selectByUsernameAndType(@Param("username") String username,
                                       @Param("userType") String userType);

    /**
     * 按 id + user_type 查单个用户。
     */
    @Select("""
            SELECT *
              FROM sys_user
             WHERE id = #{id}
               AND user_type = #{userType}
               AND deleted = 0
             LIMIT 1
            """)
    SysUserDO selectByIdAndType(@Param("id") Long id, @Param("userType") String userType);

    /**
     * 按 user_id 查 role_codes（admin / client 一并 JOIN 出）。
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