package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelMaterialCategoryListVO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialCategoryDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 素材分类列表 DO → VO 投影器（admin 端 listAllCategories 用，A1 配套）。
 *
 * <p>忽略字段：icon / description / scopeType / ownerUserId / deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelMaterialCategoryListConverter extends BaseConverter<NovelMaterialCategoryDO, NovelMaterialCategoryListVO> {

    @Override
    protected NovelMaterialCategoryListVO createTarget() {
        return NovelMaterialCategoryListVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{"icon", "description", "scopeType", "ownerUserId", "deleted", "version"};
    }
}