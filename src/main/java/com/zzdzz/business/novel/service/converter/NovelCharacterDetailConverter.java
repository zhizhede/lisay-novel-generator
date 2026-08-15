package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelCharacterDetailVO;
import com.zzdzz.business.novel.persistence.entity.NovelCharacterDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 角色档案详情 DO → VO 投影器。
 *
 * <p>详情 VO 包含所有业务字段（含 description / appearance / personalityTraits 等），
 * 忽略字段：deleted（软删标记不外露）；
 * 审计字段（createdBy/updatedBy/createTime/updateTime/version）现在暴露给前端做审计展示 + 乐观锁冲突提示。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelCharacterDetailConverter extends BaseConverter<NovelCharacterDO, NovelCharacterDetailVO> {

    @Override
    protected NovelCharacterDetailVO createTarget() {
        return NovelCharacterDetailVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{"deleted"};
    }
}