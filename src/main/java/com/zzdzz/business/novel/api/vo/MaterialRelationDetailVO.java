package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 素材关联详情 VO（小说"接力式"生成链路 · P0 业务侧）。
 *
 * <p>详见 init-202-material-relation-tables.sql。
 *
 * @author novel-generator
 * @since P5 P0 (2026-08-12)
 */
@Value
@Builder(toBuilder = true)
public class MaterialRelationDetailVO {

    /** 挂载关系 id */
    Long relationId;

    /** 素材 id */
    Long materialId;

    /** 素材标题 */
    String materialTitle;

    /** 素材类型（CHARACTER / SCENE / FORESHADOW / ...） */
    String materialType;

    /** 目标类型（OUTLINE / CHAPTER_OUTLINE / CHAPTER / VOLUME） */
    String targetType;

    /** 目标 id */
    Long targetId;

    /** 语义角色 */
    String role;

    /** 挂载来源（GENERATED / MANUAL） */
    String sourceType;

    /** 排序权重 */
    Short sortOrder;

    /** 创建时间 */
    OffsetDateTime createTime;

    /** 创建人 */
    String createdBy;
}