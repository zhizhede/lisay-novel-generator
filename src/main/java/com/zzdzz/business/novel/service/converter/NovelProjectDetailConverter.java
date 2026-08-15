package com.zzdzz.business.novel.service.converter;

import com.zzdzz.business.novel.api.vo.NovelProjectDetailVO;
import com.zzdzz.business.novel.persistence.entity.NovelProjectDO;
import com.zzdzz.common.api.converter.BaseConverter;
import org.springframework.stereotype.Component;

/**
 * 项目库详情 DO → VO 投影器。
 *
 * <p>详情 VO 包含所有业务字段（含 description / styleGuideId / targetChapterCount / targetWordCount），
 * 忽略字段：deleted / version / createdBy / updatedBy（audit 元数据不进 VO）。
 *
 * @author novel-generator
 * @since P4 (2026-08-15)
 */
@Component
public class NovelProjectDetailConverter extends BaseConverter<NovelProjectDO, NovelProjectDetailVO> {

    @Override
    protected NovelProjectDetailVO createTarget() {
        return NovelProjectDetailVO.builder().build();
    }

    @Override
    protected String[] ignoredFields() {
        // deleted 是软删标记，不外露;version 现在暴露给前端做乐观锁冲突提示
        return new String[]{"deleted"};
    }
}