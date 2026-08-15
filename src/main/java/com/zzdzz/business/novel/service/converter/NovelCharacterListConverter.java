package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelCharacterListVO;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 角色档案列表 DO → VO 投影器。
 *
 * <p>忽略字段：description / appearance / speechStyle / personalityTraits / relationships
 *       / backstory / goals / characterArc / templates / deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelCharacterListConverter extends BaseConverter<NovelCharacterDO, NovelCharacterListVO> {

    @Override
    protected NovelCharacterListVO createTarget() {
        return NovelCharacterListVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{
            "description", "appearance", "speechStyle", "personalityTraits",
            "relationships", "backstory", "goals", "characterArc",
            "templates", "deleted", "version"
        };
    }
}