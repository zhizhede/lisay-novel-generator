package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelChapterOutlineListVO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterOutlineDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 章节细纲列表 DO → VO 投影器。
 *
 * <p>忽略字段：summary / conflict / emotionArc / keyScenes / charactersMentioned / povCharacterId
 *       / wordCountTarget / versionTag / errorMessage / deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelChapterOutlineListConverter extends BaseConverter<NovelChapterOutlineDO, NovelChapterOutlineListVO> {

    @Override
    protected NovelChapterOutlineListVO createTarget() {
        return NovelChapterOutlineListVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{
            "summary", "conflict", "emotionArc", "keyScenes", "charactersMentioned",
            "povCharacterId", "wordCountTarget", "versionTag", "errorMessage",
            "deleted", "version"
        };
    }
}