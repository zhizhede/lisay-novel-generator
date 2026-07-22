package com.zzdzz.ai.persistence;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * ai_skill_definition 表的 Service 封装。
 *
 * <p>职责：Entity 读写；不涉及业务编排（业务编排归 SkillRegistry / SkillEngine）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiSkillDefinitionService {

    private final AiSkillDefinitionMapper mapper;

    /** 启动期全量加载使用。 */
    public List<AiSkillDefinition> listActive() {
        return mapper.selectAllActive();
    }

    /** 按 code 查询。 */
    public Optional<AiSkillDefinition> findByCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectByCode(code));
    }

    /** 按 code 列表批量查（DB 是镜像，主要用于管理端对账）。 */
    public List<AiSkillDefinition> findByCodes(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Collections.emptyList();
        }
        return mapper.selectList(
                new LambdaQueryWrapper<AiSkillDefinition>()
                        .in(AiSkillDefinition::getCode, codes));
    }

    /**
     * 按 ID 更新整条记录（管理端 + 热加载测试用）。
     *
     * @return 是否更新成功（id 不存在返回 false）
     */
    public boolean updateById(AiSkillDefinition entity) {
        if (entity == null || entity.getId() == null) {
            return false;
        }
        return mapper.updateById(entity) > 0;
    }

    /**
     * 按 ID 删除（管理端用，热加载测试用）。
     *
     * @return 是否删除成功
     */
    public boolean removeById(Long id) {
        if (id == null) {
            return false;
        }
        return mapper.deleteById(id) > 0;
    }

    /**
     * 按 code 更新业务字段（避开 JSONB 类型问题）。
     *
     * <p>适合管理端改 prompt / status / version，或集成测试改 DB 后 reload。
     *
     * @return 是否更新成功（code 不存在返回 false）
     */
    public boolean updateByCodeSafe(AiSkillDefinition entity) {
        if (entity == null || entity.getCode() == null) {
            return false;
        }
        return mapper.updateByCodeSafe(
                entity.getCode(),
                entity.getName(),
                entity.getDescription(),
                entity.getSystemPrompt(),
                entity.getStatus(),
                entity.getVersion() == null ? 0 : entity.getVersion(),
                entity.getMaxToolLoop() == null ? 1 : entity.getMaxToolLoop(),
                entity.getEnableRag() != null && entity.getEnableRag()
        ) > 0;
    }
}
