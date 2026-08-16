package com.zzdzz.auth.shared.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.auth.shared.persistence.entity.SysPermissionDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 共享权限码 Mapper（对应 sys_permission 表，P3 RBAC v2 重构）。
 *
 * <p>[P3-2026-08-16] Phase 1 仅创建不接入。
 */
@Mapper
public interface SysPermissionMapper extends BaseMapper<SysPermissionDO> {

    /**
     * 按 code 查权限码（跨端共享 code 命名空间，决策 C）。
     */
    @Select("""
            SELECT *
              FROM sys_permission
             WHERE code = #{code}
               AND deleted = 0
             LIMIT 1
            """)
    SysPermissionDO selectByCode(@Param("code") String code);
}