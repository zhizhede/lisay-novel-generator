package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialCategoryDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 素材分类树 Mapper（业务侧素材库）。
 */
@Mapper
public interface NovelMaterialCategoryMapper extends BaseMapper<NovelMaterialCategoryDO> {
}