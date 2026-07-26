package com.zzdzz.ai.skill.registry;

import com.zzdzz.ai.common.AiConstants;
import com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO;
import com.zzdzz.ai.service.AiSkillDefinitionService;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Skill 注册中心（Registry 模式 + L2 内存缓存）。
 *
 * <p>设计依据：
 * <ul>
 *   <li>Martin Fowler《Patterns of Enterprise Application Architecture》— Registry</li>
 *   <li>Caffeine 不在本项目依赖列表，所以用 ConcurrentHashMap 作为 L2 缓存</li>
 * </ul>
 *
 * <p>DEEP：为什么是 L2 缓存而不是 L1（DB 直查）？
 * 答：Skill 定义低频改、高频读；启动期一次性加载 → 后续请求零 DB 开销。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SkillRegistry {

    private final AiSkillDefinitionService db;

    /** 内存缓存：code → SkillDefinition。 */
    private final Map<String, SkillDefinition> cache = new ConcurrentHashMap<>();

    /**
     * 启动期全量加载（来自 SkillRegistryInitializer）。
     */
    public void reloadAll() {
        List<AiSkillDefinitionDO> active = db.listActive();
        Map<String, SkillDefinition> next = new ConcurrentHashMap<>();
        for (AiSkillDefinitionDO po : active) {
            SkillDefinition def = toSkillDefinition(po);
            next.put(def.getCode(), def);
        }
        cache.clear();
        cache.putAll(next);
        log.info("[SkillRegistry] 加载完成: active={}", cache.size());
    }

    /**
     * 单条热加载（修复校验报告缺陷 #4：Admin 修改 DB 后无需重启）。
     *
     * <p>策略：仅重新加载目标 code；目标为 ACTIVE → 更新缓存；目标不存在 → 移除缓存。
     *
     * @param code Skill code
     * @return true=已 reload，false=DB 中找不到（视为禁用）
     */
    public boolean reload(String code) {
        Optional<AiSkillDefinitionDO> po = db.findByCode(code);
        if (po.isEmpty()) {
            cache.remove(code);
            log.warn("[SkillRegistry] 单条 reload: code={} 在 DB 中不存在，已从缓存移除", code);
            return false;
        }
        AiSkillDefinitionDO entity = po.get();
        if (entity.getStatus() == null
                || entity.getStatus() != AiConstants.SKILL_STATUS_ACTIVE_NUMERIC) {
            cache.remove(code);
            log.info("[SkillRegistry] 单条 reload: code={} 状态为 {}，已从缓存移除",
                    code, entity.getStatus());
            return false;
        }
        SkillDefinition def = toSkillDefinition(entity);
        cache.put(code, def);
        log.info("[SkillRegistry] 单条 reload: code={} v={} 已更新", code, def.getVersion());
        return true;
    }

    /**
     * 按 code 查 Skill。
     *
     * @throws BizException AI_CONFIG_SKILL_NOT_FOUND / AI_SKILL_DISABLED
     */
    public SkillDefinition getRequired(String code) {
        if (code == null || code.isBlank()) {
            throw new BizException(ResultCode.AI_CONFIG_SKILL_NOT_FOUND, "skillCode 不能为空");
        }
        SkillDefinition def = cache.get(code);
        if (def == null) {
            // cache miss 时兜底查 DB（应对热加载场景）
            Optional<AiSkillDefinitionDO> po = db.findByCode(code);
            if (po.isPresent()
                    && po.get().getStatus() != null
                    && po.get().getStatus() == AiConstants.SKILL_STATUS_ACTIVE_NUMERIC) {
                def = toSkillDefinition(po.get());
                cache.put(code, def);
            } else {
                throw new BizException(ResultCode.AI_CONFIG_SKILL_NOT_FOUND,
                        "Skill 不存在或未启用: " + code);
            }
        }
        if (!AiConstants.SKILL_STATUS_ACTIVE.equals(def.getStatus())) {
            throw new BizException(ResultCode.AI_SKILL_DISABLED,
                    "Skill 已停用: " + code);
        }
        return def;
    }

    /** 统计缓存中的 Skill 数（用于健康检查）。 */
    public int size() {
        return cache.size();
    }

    /** 列出所有 Skill code（管理端用，按 code 字典序排序）。 */
    public List<String> listCodes() {
        return cache.keySet().stream().sorted().collect(java.util.stream.Collectors.toList());
    }

    /** 清空缓存（管理端 force reload 用）。 */
    public void clearCache() {
        cache.clear();
    }

    // ─────────────────────────────────────────────────────────────
    // 内部
    // ─────────────────────────────────────────────────────────────

    private SkillDefinition toSkillDefinition(AiSkillDefinitionDO po) {
        // DO status 是 Short 0/1，业务值对象 SkillDefinition.status 是 String ACTIVE/DISABLED
        String status = po.getStatus() == null
                ? AiConstants.SKILL_STATUS_ACTIVE
                : (po.getStatus() == AiConstants.SKILL_STATUS_ACTIVE_NUMERIC
                        ? AiConstants.SKILL_STATUS_ACTIVE
                        : AiConstants.SKILL_STATUS_DISABLED);
        return SkillDefinition.builder()
                .code(po.getCode())
                .name(po.getName() == null ? po.getCode() : po.getName())
                .description(po.getDescription() == null ? "" : po.getDescription())
                .systemPrompt(po.getSystemPrompt() == null ? "" : po.getSystemPrompt())
                .enableRag(Boolean.TRUE.equals(po.getEnableRag()))
                .allowToolCodes(po.getAllowToolCodes())
                .maxToolLoop(po.getMaxToolLoop() == null ? 3 : po.getMaxToolLoop())
                .status(status)
                .version(po.getCacheVersion() == null ? 1 : po.getCacheVersion())
                .updatedAt(po.getUpdateTime() == null ? OffsetDateTime.now() : po.getUpdateTime())
                .build();
    }
}
