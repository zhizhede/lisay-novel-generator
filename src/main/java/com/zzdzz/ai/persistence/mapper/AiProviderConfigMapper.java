package com.zzdzz.ai.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Optional;

/**
 * {@code ai_provider_config} 表 Mapper。
 *
 * <p>所有方法都必须落在 {@link BaseMapper} 提供的能力之内或用 {@code @Select} 注解；
 * 禁止写 XML（项目约定）。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2 强制目录结构，Mapper 落在
 * {@code <domain>.persistence.mapper} 子包，与 Entity（{@code .persistence.entity}）分离。
 *
 * <p>P2-now 扩展（2026-07-26）：新增 {@code scope_type / owner_user_id} 隔离字段后，
 * 增加：
 * <ul>
 *   <li>{@link #selectByScopeAndOwner}：按 scope + owner 精确查（admin 端按 owner_user_id=0 查全局；client 端按 owner 查自己的）</li>
 *   <li>{@link #selectVisibleToUser}：client 端查"全局 + 本人私有"的可见范围</li>
 * </ul>
 */
@Mapper
public interface AiProviderConfigMapper extends BaseMapper<AiProviderConfigDO> {

    /** 启动期全量加载：所有启用且未删除的 Provider（同时填充 idIndex 与 userPrivateModelIndex）。 */
    @Select("""
            SELECT * FROM ai_provider_config
             WHERE status = 1 AND deleted = 0
             ORDER BY scope_type, owner_user_id, provider_code
            """)
    List<AiProviderConfigDO> selectAllEnabled();

    /**
     * 按 {@code (scope_type, owner_user_id, provider_code)} 精确查一条。
     * <p>P2-now：用于校验"创建/更新时唯一性"（不依赖 LambdaQueryWrapper 拼字符串）。
     *
     * @param scopeType   0=全局 / 1=用户私有（见 {@link com.zzdzz.ai.common.ModelScope}）
     * @param ownerUserId GLOBAL=0；USER=sys_client_user.id
     * @param code        provider_code
     */
    @Select("""
            SELECT * FROM ai_provider_config
             WHERE scope_type = #{scopeType}
               AND owner_user_id = #{ownerUserId}
               AND provider_code = #{code}
               AND deleted = 0
             LIMIT 1
            """)
    Optional<AiProviderConfigDO> selectByScopeAndOwner(@Param("scopeType") Integer scopeType,
                                                       @Param("ownerUserId") Long ownerUserId,
                                                       @Param("code") String code);

    /**
     * client 端查"系统全局 + 本人私有"可见范围（用于 client 下拉数据源）。
     * <p>SQL：{@code (scope_type=0) OR (scope_type=1 AND owner_user_id=?)}
     */
    @Select("""
            SELECT * FROM ai_provider_config
             WHERE deleted = 0
               AND status = 1
               AND (scope_type = 0
                    OR (scope_type = 1 AND owner_user_id = #{ownerUserId}))
             ORDER BY scope_type, provider_code
            """)
    List<AiProviderConfigDO> selectVisibleToUser(@Param("ownerUserId") Long ownerUserId);
}