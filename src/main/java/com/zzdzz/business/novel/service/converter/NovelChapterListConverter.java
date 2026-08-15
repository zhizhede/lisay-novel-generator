package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelChapterListVO;
import com.zzdzz.business.novel.persistence.entity.NovelChapterDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 章节列表 DO → VO 投影器。
 *
 * <p>忽略字段：content / summary / wordCountActual / povCharacterId / templateId
 *       / versionTag / errorMessage / deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelChapterListConverter extends BaseConverter<NovelChapterDO, NovelChapterListVO> {

    @Override
    protected NovelChapterListVO createTarget() {
        return NovelChapterListVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{
            "content", "summary", "wordCountActual", "povCharacterId", "templateId",
            "versionTag", "errorMessage", "deleted", "version"
        };
    }
}