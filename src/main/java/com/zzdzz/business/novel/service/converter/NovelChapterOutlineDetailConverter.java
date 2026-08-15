package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelChapterOutlineDetailVO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 章节细纲详情 DO → VO 投影器。
 *
 * <p>详情 VO 包含所有业务字段（含 summary / conflict / emotionArc / keyScenes 等），
 * 忽略字段：deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelChapterOutlineDetailConverter extends BaseConverter<NovelChapterOutlineDO, NovelChapterOutlineDetailVO> {

    @Override
    protected NovelChapterOutlineDetailVO createTarget() {
        return NovelChapterOutlineDetailVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{"deleted", "version"};
    }
}