package com.zzdzz.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO;
import com.zzdzz.ai.persistence.mapper.AiSkillDefinitionMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * {@code ai_skill_definition} 表的 Service 封装。
 *
 * <p>路径说明：按 DEVELOPMENT-STANDARDS §3.2.2，Service 落在 {@code <domain>.service}。
 *
 * <p>职责：Entity 读写；不涉及业务编排（业务编排归 {@code SkillRegistry} / {@code SkillEngine}）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiSkillDefinitionService {

    private final AiSkillDefinitionMapper mapper;

    /** 启动期全量加载使用。 */
    public List<AiSkillDefinitionDO> listActive() {
        return mapper.selectAllActive();
    }

    /** 按 {@code code} 查询。 */
    public Optional<AiSkillDefinitionDO> findByCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(mapper.selectByCode(code));
    }

    /** 按 {@code code} 列表批量查（DB 是镜像，主要用于管理端对账）。 */
    public List<AiSkillDefinitionDO> findByCodes(List<String> codes) {
        if (codes == null || codes.isEmpty()) {
            return Collections.emptyList();
        }
        return mapper.selectList(
                new LambdaQueryWrapper<AiSkillDefinitionDO>()
                        .in(AiSkillDefinitionDO::getCode, codes));
    }

    /**
     * 按 ID 更新整条记录（管理端 + 热加载测试用）。
     *
     * @return 是否更新成功（{@code id} 不存在返回 {@code false}）
     */
    public boolean updateById(AiSkillDefinitionDO entity) {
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
     * 按 {@code code} 更新业务字段（避开 JSONB 类型问题）。
     *
     * <p>适合管理端改 {@code prompt} / {@code status} / {@code cacheVersion}，或集成测试改 DB 后 reload。
     *
     * @return 是否更新成功（{@code code} 不存在返回 {@code false}）
     */
    public boolean updateByCodeSafe(AiSkillDefinitionDO entity) {
        if (entity == null || entity.getCode() == null) {
            return false;
        }
        return mapper.updateByCodeSafe(
                entity.getCode(),
                entity.getName(),
                entity.getDescription(),
                entity.getSystemPrompt(),
                entity.getStatus(),
                entity.getCacheVersion() == null ? 0 : entity.getCacheVersion(),
                entity.getMaxToolLoop() == null ? 1 : entity.getMaxToolLoop(),
                entity.getEnableRag() != null && entity.getEnableRag()
        ) > 0;
    }
}