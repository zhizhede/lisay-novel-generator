package com.zzdzz.business.novel.api.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 角色档案流式生成请求（P4 D-10）。
 *
 * <p>触发 5 层 Skill 顺序生成，每层生成完成后通过 SSE 推送给前端。
 */
@Data
public class CharacterProfileStreamRequest {

    @NotBlank
    @Size(max = 2048)
    private String characterConcept;

    /**
     * 留白权限梯度：CORE_LOCKED_SURFACE_LIMITED | CORE_ANCHORED_SURFACE_OPEN
     */
    @NotBlank
    private String blankPermission;

    /**
     * 内核类型：STATIC | EVOLVING
     */
    private String coreType;

    /**
     * 角色级别：L1 | L2 | L3 | L4
     */
    private String level;

    /**
     * 原作溯源（用于题材配置）
     */
    @Size(max = 200)
    private String workOrigin;

    /**
     * 项目 ID（用于数据归属）
     */
    private Long projectId;
}