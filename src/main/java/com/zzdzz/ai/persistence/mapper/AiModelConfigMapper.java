package com.zzdzz.ai.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.ai.persistence.entity.AiModelConfigDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * {@code ai_model_config} 表 Mapper。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2，Mapper 落在 {@code <domain>.persistence.mapper}。
 */
@Mapper
public interface AiModelConfigMapper extends BaseMapper<AiModelConfigDO> {

    /** 启动期全量加载：所有启用且未删除的 Model（按 priority 升序）。 */
    @Select("""
            SELECT * FROM ai_model_config
             WHERE status = 1 AND deleted = 0
             ORDER BY priority, model_code
            """)
    List<AiModelConfigDO> selectAllEnabled();

    /**
     * 取指定 type 的全局默认 Model（{@code is_default=1}，DB 唯一索引
     * {@code uk_ai_model_default_per_type} 保证至多 1 行）。
     *
     * @param modelType 取值：{@code CHAT} / {@code EMBED} / {@code RERANK} / {@code VISION}
     */
    @Select("""
            SELECT * FROM ai_model_config
             WHERE model_type = #{modelType}
               AND is_default = 1
               AND deleted = 0
             LIMIT 1
            """)
    AiModelConfigDO selectDefaultByType(String modelType);
}