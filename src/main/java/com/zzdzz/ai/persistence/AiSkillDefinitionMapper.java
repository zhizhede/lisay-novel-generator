package com.zzdzz.ai.persistence;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * ai_skill_definition 表 Mapper。
 *
 * <p>所有方法都必须落在 BaseMapper 提供的能力之内，禁止写 XML（项目约定）。
 */
@Mapper
public interface AiSkillDefinitionMapper extends BaseMapper<AiSkillDefinition> {

    /** 拉取所有 ACTIVE 状态的 Skill（启动期同步使用）。 */
    @Select("""
            SELECT * FROM ai_skill_definition
             WHERE status = 'ACTIVE'
             ORDER BY code
            """)
    List<AiSkillDefinition> selectAllActive();

    /** 按 code 查询单条。 */
    @Select("""
            SELECT * FROM ai_skill_definition
             WHERE code = #{code}
             LIMIT 1
            """)
    AiSkillDefinition selectByCode(String code);

    /**
     * 按 code 更新部分字段（避开 JSONB 列的类型问题）。
     *
     * <p>使用 {@code ::jsonb} 显式 cast 解决 MyBatis-Plus 默认 updateById 把 List 序列化为 varchar 写入
     * PostgreSQL JSONB 列的类型不匹配错误。
     *
     * <p>本方法只更新：name / description / system_prompt / status / version / max_tool_loop /
     * enable_rag。JSONB 字段（rag_config / allow_tool_codes / model_constraint / llm_params）
     * 不在更新范围内。
     *
     * @return 影响行数（0 = code 不存在）
     */
    @Update("""
            UPDATE ai_skill_definition SET
                name = #{name},
                description = #{description},
                system_prompt = #{systemPrompt},
                status = #{status},
                version = #{version},
                max_tool_loop = #{maxToolLoop},
                enable_rag = #{enableRag},
                updated_at = NOW()
            WHERE code = #{code}
            """)
    int updateByCodeSafe(@Param("code") String code,
                         @Param("name") String name,
                         @Param("description") String description,
                         @Param("systemPrompt") String systemPrompt,
                         @Param("status") String status,
                         @Param("version") int version,
                         @Param("maxToolLoop") int maxToolLoop,
                         @Param("enableRag") boolean enableRag);
}
