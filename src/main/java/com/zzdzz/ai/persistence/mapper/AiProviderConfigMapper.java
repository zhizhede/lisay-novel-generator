package com.zzdzz.ai.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.ai.persistence.entity.AiProviderConfigDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * {@code ai_provider_config} 表 Mapper。
 *
 * <p>所有方法都必须落在 {@link BaseMapper} 提供的能力之内或用 {@code @Select} 注解；
 * 禁止写 XML（项目约定）。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2 强制目录结构，Mapper 落在
 * {@code <domain>.persistence.mapper} 子包，与 Entity（{@code .persistence.entity}）分离。
 */
@Mapper
public interface AiProviderConfigMapper extends BaseMapper<AiProviderConfigDO> {

    /** 启动期全量加载：所有启用且未删除的 Provider。 */
    @Select("""
            SELECT * FROM ai_provider_config
             WHERE status = 1 AND deleted = 0
             ORDER BY provider_code
            """)
    List<AiProviderConfigDO> selectAllEnabled();
}