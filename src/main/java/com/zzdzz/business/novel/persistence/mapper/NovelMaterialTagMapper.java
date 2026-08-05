package com.zzdzz.business.novel.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zzdzz.business.novel.persistence.entity.NovelMaterialTagDO;
import org.apache.ibatis.annotations.Mapper;

/**
 * 素材标签 Mapper（业务侧素材库）。
 */
@Mapper
public interface NovelMaterialTagMapper extends BaseMapper<NovelMaterialTagDO> {
}