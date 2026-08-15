package com.zzdzz.business.novel.api.vo;

import lombok.Builder;
import lombok.Value;

import java.time.OffsetDateTime;

/**
 * 素材分类列表 VO（admin 端 listAllCategories 用，A1 配套）。
 *
 * <p>字段集与 {@link com.zzdzz.business.novel.persistence.entity.NovelMaterialCategoryDO} 业务字段对齐：
 * <ul>
 *   <li>保留：id / code / name / parentId / sortOrder / status / createTime</li>
 *   <li>省略：icon / description / scopeType / ownerUserId / updateTime
 *       （详情才用 / audit 元数据不进 VO）</li>
 * </ul>
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Value
@Builder(toBuilder = true)
public class NovelMaterialCategoryListVO {
    Long id;
    String code;
    String name;
    Long parentId;
    Short sortOrder;
    Short status;
    OffsetDateTime createTime;
}