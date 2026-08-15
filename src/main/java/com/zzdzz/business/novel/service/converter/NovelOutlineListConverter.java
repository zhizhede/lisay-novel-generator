package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelOutlineListVO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 大纲库列表 DO → VO 投影器。
 *
 * <p>忽略字段：summary / plotPoints / themes / volumeStructure / deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelOutlineListConverter extends BaseConverter<NovelOutlineDO, NovelOutlineListVO> {

    @Override
    protected NovelOutlineListVO createTarget() {
        return NovelOutlineListVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{"summary", "plotPoints", "themes", "volumeStructure", "deleted", "version"};
    }
}