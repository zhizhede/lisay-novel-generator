package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelProjectListVO;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 项目库列表 DO → VO 投影器。
 *
 * <p>忽略字段：description（列表不需要）/ deleted / version / createdBy / updatedBy。
 *
 * @see NovelProjectListVO
 * @see com.zzdzz.common.api.converter.BaseConverter
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelProjectListConverter extends BaseConverter<NovelProjectDO, NovelProjectListVO> {

    @Override
    protected NovelProjectListVO createTarget() {
        return NovelProjectListVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        return new String[]{"description", "deleted", "version"};
    }
}