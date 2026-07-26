package com.zzdzz.ai.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * {@code ai_skill_definition} 表 Mapper。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2，Mapper 落在 {@code <domain>.persistence.mapper}。
 */
@Mapper
public interface AiSkillDefinitionMapper extends BaseMapper<AiSkillDefinitionDO> {

    /** 拉取所有启用状态的 Skill（启动期同步使用）。{@code status=1} 对应 SMALLINT 启用值。 */
    @Select("""
            SELECT * FROM ai_skill_definition
             WHERE status = 1 AND deleted = 0
             ORDER BY code
            """)
    List<AiSkillDefinitionDO> selectAllActive();

    /** 按 code 查询单条（仅未软删除，与 selectAllActive 过滤一致）。 */
    @Select("""
            SELECT * FROM ai_skill_definition
             WHERE code = #{code}
               AND deleted = 0
             LIMIT 1
            """)
    AiSkillDefinitionDO selectByCode(String code);

    /**
     * 按 code 更新部分业务字段（避开 JSONB 列的类型问题）。
     *
     * <p>使用显式字段映射解决 MyBatis-Plus 默认 {@code updateById} 把 {@code List} 序列化为
     * {@code varchar} 写入 PostgreSQL JSONB 列时的类型不匹配错误。
     *
     * <p>本方法只更新：{@code name} / {@code description} / {@code systemPrompt} /
     * {@code status} / {@code cacheVersion}（业务版本号）/ {@code maxToolLoop} / {@code enableRag}。
     * JSONB 字段（{@code rag_config} / {@code allow_tool_codes} / {@code model_constraint} /
     * {@code llm_params}）不在更新范围内。
     *
     * @return 影响行数（{@code 0} = code 不存在）
     */
    @Update("""
            UPDATE ai_skill_definition SET
                name = #{name},
                description = #{description},
                system_prompt = #{systemPrompt},
                status = #{status},
                cache_version = #{cacheVersion},
                max_tool_loop = #{maxToolLoop},
                enable_rag = #{enableRag},
                update_time = NOW()
            WHERE code = #{code}
              AND deleted = 0
            """)
    int updateByCodeSafe(@Param("code") String code,
                         @Param("name") String name,
                         @Param("description") String description,
                         @Param("systemPrompt") String systemPrompt,
                         @Param("status") Short status,
                         @Param("cacheVersion") int cacheVersion,
                         @Param("maxToolLoop") int maxToolLoop,
                         @Param("enableRag") boolean enableRag);
}