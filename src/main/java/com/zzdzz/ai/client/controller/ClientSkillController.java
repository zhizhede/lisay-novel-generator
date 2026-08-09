package com.zzdzz.ai.client.controller;

import com.zzdzz.ai.skill.model.SkillDefinition;
import com.zzdzz.ai.skill.registry.SkillRegistry;
import com.zzdzz.common.annotation.RequiresPermission;
import com.zzdzz.common.exception.BizException;
import com.zzdzz.common.result.Result;
import com.zzdzz.common.result.ResultCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 客户端 Skill 库只读端点（P4 CRUD 阶段补齐）。
 *
 * <p>客户端用户能浏览所有 Skill（只读），但不能修改。
 * 修改权限由 admin 端 {@code /api/admin/ai/skill} 持有。
 *
 * @author novel-generator
 * @since P4 CRUD (2026-08-08)
 */
@Slf4j
@RestController
@RequestMapping("/api/client/ai/skill")
@RequiredArgsConstructor
public class ClientSkillController {

    private final SkillRegistry skillRegistry;

    /**
     * 列出所有 Skill code + name（轻量字典，列表页用）。
     */
    @GetMapping("/codes")
    @RequiresPermission("novel:my-skill:list")
    public Result<List<SkillCodeVO>> listCodes() {
        List<SkillCodeVO> codes = skillRegistry.listCodes().stream()
                .map(code -> {
                    SkillDefinition def;
                    try {
                        def = skillRegistry.getRequired(code);
                    } catch (Exception e) {
                        return null;
                    }
                    return new SkillCodeVO(code, def.getName(),
                            null,  // SkillDefinition 没有 category 字段
                            def.getDescription());
                })
                .filter(java.util.Objects::nonNull)
                .toList();
        return Result.success(codes);
    }

    /**
     * 查看单个 Skill 详情（含 systemPrompt 完整正文）。
     */
    @GetMapping("/{code}")
    @RequiresPermission("novel:my-skill:list")
    public Result<SkillDetailVO> getSkill(@PathVariable String code) {
        SkillDefinition def;
        try {
            def = skillRegistry.getRequired(code);
        } catch (BizException e) {
            throw new BizException(ResultCode.AI_CONFIG_SKILL_NOT_FOUND, "Skill 不存在或未启用: " + code);
        }
        return Result.success(new SkillDetailVO(
                def.getCode(),
                def.getName(),
                def.getDescription(),
                def.getSystemPrompt(),
                def.getVersion()
        ));
    }

    // ──────── VO（本地简单定义，避免跨包共享） ────────

    public record SkillCodeVO(String code, String name, String category, String description) {}

    public record SkillDetailVO(String code, String name, String description,
                                String systemPrompt, Integer version) {}
}