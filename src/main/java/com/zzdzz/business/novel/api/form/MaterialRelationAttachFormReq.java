package com.zzdzz.business.novel.api.form;

import com.zzdzz.business.novel.common.NovelConstants;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 素材关联手动挂载 FormReq（小说"接力式"生成链路 · P0 业务侧）。
 *
 * <p>详见 init-202-material-relation-tables.sql。
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@Data
public class MaterialRelationAttachFormReq {

    /** 素材 id */
    @NotNull(message = "素材 id 不能为空")
    private Long materialId;

    /**
     * 目标类型：OUTLINE / CHAPTER_OUTLINE / CHAPTER / VOLUME
     */
    @NotBlank(message = "目标类型不能为空")
    private String targetType;

    /** 目标 id */
    @NotNull(message = "目标 id 不能为空")
    private Long targetId;

    /**
     * 语义角色：REFERENCE（默认）/ FORESHADOW / INSPIRATION
     */
    private String role = NovelConstants.RELATION_ROLE_REFERENCE;
}