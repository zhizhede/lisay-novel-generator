package com.zzdzz.ai.controller;

import com.zzdzz.ai.common.AiModuleInfo;
import com.zzdzz.ai.persistence.entity.AiSkillDefinitionDO;
import com.zzdzz.ai.persistence.entity.AuditLogDO;
import com.zzdzz.ai.service.AiSkillDefinitionService;
import com.zzdzz.ai.service.AuditLogService;
import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Admin 后台 - Skill 管理 + 审计查询 API。
 *
 * <p>所有路径前缀 {@code /api/admin/ai/skill}（在 admin 端点下，由 AuthInterceptor 强制要求 ADMIN userType）。
 *
 * <p>端点：
 * <ul>
 *   <li>{@code GET    /health}                       ── 健康检查</li>
 *   <li>{@code GET    /codes}                        ── 列出已缓存 Skill code</li>
 *   <li>{@code GET    /audit/recent?skillCode=&limit=} ── 某 Skill 最近 N 条审计</li>
 *   <li>{@code GET    /audit/{traceId}}              ── 按 traceId 查（调试用）</li>
 *   <li>{@code GET    /{code}}                       ── Skill 详情（DB 直查，可编辑回显）</li>
 *   <li>{@code PUT    /{code}}                       ── 更新 Skill（仅 name/description/systemPrompt/status/maxToolLoop）</li>
 *   <li>{@code POST   /reload}                       ── 全量 reload</li>
 *   <li>{@code POST   /reload/{code}}                ── 单条 reload</li>
 * </ul>
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/ai/skill")
@RequiredArgsConstructor
public class SkillAdminController {

    private final SkillRegistry registry;
    private final AiSkillDefinitionService skillService;
    private final AuditLogService auditService;

    /** 模块健康检查（P1.12 已实现）。 */
    @GetMapping("/health")
    public Result<Map<String, Object>> health() {
        return Result.success(Map.of(
                "module", "lisay-govel-generator-ai",
                "phase", "P1",
                "loadedSkills", registry.size(),
                "auditBackend", "postgres"));
    }

    /** 已加载 Skill code 列表（P1.12 已实现）。 */
    @GetMapping("/codes")
    public Result<List<String>> listCodes() {
        return Result.success(registry.listCodes());
    }

    /**
     * Skill 详情（DB 直读，不走缓存）。用于 Admin 编辑回显。
     */
    @GetMapping("/{code}")
    public Result<AiSkillDefinitionDO> getByCode(@PathVariable String code) {
        AiSkillDefinitionDO def = skillService.findByCode(code)
                .orElseThrow(() -> new BizException(
                        ResultCode.AI_CONFIG_SKILL_NOT_FOUND,
                        "Skill 不存在: " + code));
        return Result.success(def);
    }

    /**
     * 更新 Skill 业务字段（避开 JSONB 列的类型问题）。
     *
     * <p>更新后自动触发单条 reload，无需重启。
     */
    @PutMapping("/{code}")
public Result<Boolean> update(@PathVariable String code,
                                  @RequestBody AiSkillDefinitionDO body) {
        // 防御：防止前端传不同 code
        if (body.getCode() != null && !body.getCode().equals(code)) {
            throw new BizException(ResultCode.AI_INPUT_INVALID_CHARSET,
                    "URL code 与 body.code 不一致");
        }
        body.setCode(code);

        boolean ok = skillService.updateByCodeSafe(body);
        if (!ok) {
            throw new BizException(ResultCode.AI_CONFIG_SKILL_NOT_FOUND,
                    "Skill 不存在: " + code);
        }
        // 自动 reload
        boolean reloaded = registry.reload(code);
        log.info("[SkillAdmin] update 成功 code={} reload={}", code, reloaded);
        return Result.success(true);
    }

    /** 全量 reload。 */
    @PostMapping("/reload")
    public Result<String> reload() {
        registry.reloadAll();
        log.info("[SkillAdmin] 强制 reload 完成");
        return Result.success("reload ok, total=" + registry.size());
    }

    /** 单条 reload（缺陷 #4 修复）。 */
    @PostMapping("/reload/{code}")
    public Result<Boolean> reloadOne(@PathVariable String code) {
        boolean ok = registry.reload(code);
        return Result.success(ok);
    }

    /**
     * 按 Skill code 查最近 N 条审计（Admin 后台频次分析）。
     */
    @GetMapping("/audit/recent")
    public Result<List<AuditLogDO>> recent(@RequestParam String skillCode,
                                          @RequestParam(defaultValue = "20") int limit) {
        return Result.success(auditService.findRecentBySkill(skillCode, limit));
    }

    /**
     * 按 traceId 查所有审计（跨子调用串联，调试用）。
     */
    @GetMapping("/audit/{traceId}")
    public Result<List<AuditLogDO>> byTrace(@PathVariable String traceId) {
        return Result.success(auditService.findByTraceId(traceId));
    }

    /** 通过 SkillDefinition（缓存视图）的 code 列表。 */
    public SkillDefinition getCached(String code) {
        return registry.getRequired(code);
    }

    /** 模块标识。 */
    public String moduleName() {
        return AiModuleInfo.MODULE_NAME;
    }
}
