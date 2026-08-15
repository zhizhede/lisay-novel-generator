package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelOutlineDetailVO;
import com.zzdzz.business.novel.persistence.entity.NovelOutlineDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 大纲库详情 DO → VO 投影器。
 *
 * <p>详情 VO 包含所有业务字段（含 summary / plotPoints / themes / volumeStructure），
 * 忽略字段：deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelOutlineDetailConverter extends BaseConverter<NovelOutlineDO, NovelOutlineDetailVO> {

    @Override
    protected NovelOutlineDetailVO createTarget() {
        return NovelOutlineDetailVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{"deleted", "version"};
    }
}