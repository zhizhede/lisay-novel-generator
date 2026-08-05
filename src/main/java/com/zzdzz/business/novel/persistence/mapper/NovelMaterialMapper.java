package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 素材主表 Mapper（业务侧素材库）。
 */
@Mapper
public interface NovelMaterialMapper extends BaseMapper<NovelMaterialDO> {
}