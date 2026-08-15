package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.MaterialDetailVO;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 素材详情 DO → VO 投影器。
 *
 * <p>详情 VO 包含所有业务字段（含 content / summary / wordCountActual 等），
 * 忽略字段：deleted / version / createdBy / updatedBy。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelMaterialDetailConverter extends BaseConverter<NovelMaterialDO, MaterialDetailVO> {

    @Override
    protected MaterialDetailVO createTarget() {
        return MaterialDetailVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{"deleted", "version"};
    }
}