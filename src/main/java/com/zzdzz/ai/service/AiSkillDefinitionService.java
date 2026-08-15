package com.zzdzz.ai.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zzdzz.ai.api.form.AiSkillDefinitionUpdateFormReq;
import com.zzdzz.ai.api.vo.AiSkillDefinitionVO;
import com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO;
import com.zzdzz.ai.persistence.mapper.AiSkillDefinitionMapper;
import com.zzdzz.ai.service.converter.AiSkillDefinitionConverter;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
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
    private final AiSkillDefinitionConverter converter;   // A1 配套
    // [A1 深修复 2026-08-16] SkillRegistry 与 AiSkillDefinitionService 互相依赖
    // （SkillRegistry 已有 db 字段反向依赖），使用 setter 注入 + @Lazy 打破循环
    @lombok.Setter
    @org.springframework.context.annotation.Lazy
    private SkillRegistry skillRegistry;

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

    /**
     * 按 code 查询返回 VO（admin getByCode 用，A1 配套）。
     * findByCode 仍返回 DO（供 SkillRegistry 等内部组件使用）。
     */
    public Optional<AiSkillDefinitionVO> findByCodeAsVO(String code) {
        return findByCode(code).map(converter::toVO);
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

    /**
     * 客户端更新（接收 FormReq，自动 reload，A1 深修复）。
     * <p>替代 Controller 接收 DO 的反模式。
     *
     * @return reload 是否成功（不影响 DB update 结果）
     * @throws BizException Skill 不存在时抛 AI_CONFIG_SKILL_NOT_FOUND
     */
    public boolean updateByCodeFromForm(String code, AiSkillDefinitionUpdateFormReq form) {
        if (code == null || code.isBlank()) {
            throw new BizException(ResultCode.AI_INPUT_INVALID_CHARSET, "Skill code 不能为空");
        }
        // 防御：FormReq 不应带 code 字段（URL 决定）
        if (form == null) {
            throw new BizException(ResultCode.AI_INPUT_EMPTY, "更新表单不能为空");
        }

        AiSkillDefinitionDO entity = new AiSkillDefinitionDO();
        entity.setCode(code);
        entity.setName(form.getName());
        entity.setDescription(form.getDescription());
        entity.setSystemPrompt(form.getSystemPrompt());
        entity.setStatus(form.getStatus());
        entity.setMaxToolLoop(form.getMaxToolLoop());
        entity.setEnableRag(form.getEnableRag());
        entity.setAllowToolCodes(form.getAllowToolCodes());   // DO 字段是 List<String>

        boolean updated = updateByCodeSafe(entity);
        if (!updated) {
            throw new BizException(ResultCode.AI_CONFIG_SKILL_NOT_FOUND,
                    "Skill 不存在: " + code);
        }
        // DB 更新成功后自动 reload（业务规则：管理员改完 Skill 必须立即生效）
        boolean reloaded = skillRegistry.reload(code);
        log.info("[AiSkillDefinitionService] update 成功 code={} reload={}", code, reloaded);
        return reloaded;
    }
}