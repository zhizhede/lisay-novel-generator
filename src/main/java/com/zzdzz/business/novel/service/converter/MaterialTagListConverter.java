package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.MaterialTagVO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialTagDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 素材标签 DO → VO 投影器（admin 端 listTags 用，A1 配套）。
 *
 * <p>忽略字段：description / useCount / lastUsedTime / ownerUserId / deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class MaterialTagListConverter extends BaseConverter<NovelMaterialTagDO, MaterialTagVO> {

    @Override
    protected MaterialTagVO createTarget() {
        return MaterialTagVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{"description", "useCount", "lastUsedTime", "ownerUserId", "deleted", "version"};
    }
}