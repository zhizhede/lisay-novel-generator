package com.zzdzz.ai.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Optional;

/**
 * {@code ai_model_config} 表 Mapper。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2，Mapper 落在 {@code <domain>.persistence.mapper}。
 *
 * <p>P2-now 扩展（2026-07-26）：增加 {@code scope / owner} 过滤的查询方法。
 */
@Mapper
public interface AiModelConfigMapper extends BaseMapper<AiModelConfigDO> {

    /** 启动期全量加载：所有启用且未删除的 Model（按 priority 升序）。 */
    @Select("""
            SELECT * FROM ai_model_config
             WHERE status = 1 AND deleted = 0
             ORDER BY scope_type, owner_user_id, priority, model_code
            """)
    List<AiModelConfigDO> selectAllEnabled();

    /**
     * 取指定 type 的全局默认 Model（{@code is_default=1}，DB 唯一索引
     * {@code uk_ai_model_default_per_type} 保证至多 1 行）。
     *
     * <p>P2-now：仅在全局范围内取默认（{@code scope_type=0 AND owner_user_id=0}）；
     * 用户私有不参与"全局默认"概念，避免客户端用户的私有 model 影响他人路由。
     *
     * @param modelType 取值：{@code CHAT} / {@code EMBED} / {@code RERANK} / {@code VISION}
     */
    @Select("""
            SELECT * FROM ai_model_config
             WHERE model_type = #{modelType}
               AND is_default = 1
               AND scope_type = 0
               AND owner_user_id = 0
               AND deleted = 0
             LIMIT 1
            """)
    AiModelConfigDO selectDefaultByType(String modelType);

    /**
     * 按 {@code (scope_type, owner_user_id, model_code)} 精确查一条。
     * <p>P2-now：用于创建/更新校验。
     */
    @Select("""
            SELECT * FROM ai_model_config
             WHERE scope_type = #{scopeType}
               AND owner_user_id = #{ownerUserId}
               AND model_code = #{code}
               AND deleted = 0
             LIMIT 1
            """)
    Optional<AiModelConfigDO> selectByScopeAndOwner(@Param("scopeType") Integer scopeType,
                                                    @Param("ownerUserId") Long ownerUserId,
                                                    @Param("code") String code);

    /**
     * client 端查"系统全局 + 本人私有"可见 Model（用于 client 下拉、列表）。
     * <p>SQL：{@code (scope_type=0) OR (scope_type=1 AND owner_user_id=?)}
     */
    @Select("""
            SELECT * FROM ai_model_config
             WHERE deleted = 0
               AND status = 1
               AND (scope_type = 0
                    OR (scope_type = 1 AND owner_user_id = #{ownerUserId}))
             ORDER BY scope_type, priority, model_code
            """)
    List<AiModelConfigDO> selectVisibleToUser(@Param("ownerUserId") Long ownerUserId);
}