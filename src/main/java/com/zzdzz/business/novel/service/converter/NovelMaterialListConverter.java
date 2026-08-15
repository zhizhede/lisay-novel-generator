package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.MaterialListVO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 素材列表 DO → VO 投影器。
 *
 * <p>忽略字段：content / summary / wordCountActual / povCharacterId / templateId
 *       / versionTag / errorMessage / deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelMaterialListConverter extends BaseConverter<NovelMaterialDO, MaterialListVO> {

    @Override
    protected MaterialListVO createTarget() {
        return MaterialListVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{
            "content", "summary", "wordCountActual", "povCharacterId", "templateId",
            "versionTag", "errorMessage", "deleted", "version"
        };
    }
}