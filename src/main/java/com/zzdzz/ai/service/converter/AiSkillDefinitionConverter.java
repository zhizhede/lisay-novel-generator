package com.zzdzz.ai.service.converter;

import com.zzdzz.ai.api.vo.AiSkillDefinitionVO;
import com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * AI Skill 定义 DO → VO 投影器（admin 端 getByCode 用，A1 配套）。
 *
 * <p>忽略字段：ragConfig / modelConstraint / llmParams（JSONB 大字段，详情展示时按需新增 DetailVO）
 *       / deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class AiSkillDefinitionConverter extends BaseConverter<AiSkillDefinitionDO, AiSkillDefinitionVO> {

    @Override
    protected AiSkillDefinitionVO createTarget() {
        return AiSkillDefinitionVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{"ragConfig", "modelConstraint", "llmParams", "deleted", "version"};
    }
}